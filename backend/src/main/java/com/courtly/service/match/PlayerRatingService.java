package com.courtly.service.match;

import com.courtly.domain.match.Match;
import com.courtly.domain.match.MatchPlayer;
import com.courtly.domain.match.MatchRepository;
import com.courtly.domain.match.PlayerRatingHistory;
import com.courtly.domain.match.PlayerRatingHistoryRepository;
import com.courtly.domain.match.PlayerStatistics;
import com.courtly.domain.match.PlayerStatisticsRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Elo 1000 diem, san 100; tran doi dung diem trung binh cua hai thanh vien (2.2.6). */
@Service
@RequiredArgsConstructor
public class PlayerRatingService {

    static final BigDecimal RATING_FLOOR = BigDecimal.valueOf(100);
    private static final int EXPERIENCED_MATCH_THRESHOLD = 30;
    private static final BigDecimal NEW_PLAYER_K = BigDecimal.valueOf(40);
    private static final BigDecimal EXPERIENCED_PLAYER_K = BigDecimal.valueOf(16);

    private final MatchRepository matchRepository;
    private final PlayerStatisticsRepository statisticsRepository;
    private final PlayerRatingHistoryRepository historyRepository;

    @Transactional
    public void applyConfirmedMatch(UUID matchId) {
        if (historyRepository.existsByMatchId(matchId)) {
            return;
        }
        matchRepository.findConfirmedWithPlayers(matchId)
                .filter(match -> !match.isExcludedFromRating())
                .ifPresent(this::apply);
    }

    /**
     * Doi soat Elo tu dau theo thu tu tran, dong thoi khoi phuc lich su bi lech.
     * Tinh hoan toan trong bo nho (nap thong ke mot lan, dem so tran da tinh bang map, luu lich su theo lo)
     * de chay nhanh voi hang nghin tran; ket qua giong het tinh tung tran bang {@link #applyConfirmedMatch}.
     */
    @Transactional
    public void reconcileAll() {
        historyRepository.deleteAllInBatch();
        Map<UUID, PlayerStatistics> statistics = new java.util.HashMap<>();
        statisticsRepository.findAll().forEach(item -> {
            item.setRatingScore(PlayerStatistics.DEFAULT_RATING);
            statistics.put(item.getUserId(), item);
        });
        Map<UUID, Long> ratedMatches = new java.util.HashMap<>();
        List<PlayerRatingHistory> histories = new java.util.ArrayList<>();

        matchRepository.findAllConfirmedWithPlayers().stream()
                .filter(match -> !match.isExcludedFromRating())
                .forEach(match -> {
                    Map<UUID, PlayerStatistics> players = match.getPlayers().stream()
                            .map(player -> statistics.computeIfAbsent(player.getUser().getId(), id -> new PlayerStatistics(player.getUser())))
                            .collect(Collectors.toMap(PlayerStatistics::getUserId, Function.identity()));
                    histories.addAll(rate(match, players, userId -> ratedMatches.getOrDefault(userId, 0L)));
                    match.getPlayers().forEach(player -> ratedMatches.merge(player.getUser().getId(), 1L, Long::sum));
                });

        statisticsRepository.saveAll(statistics.values());
        for (int from = 0; from < histories.size(); from += HISTORY_BATCH) {
            historyRepository.saveAll(histories.subList(from, Math.min(from + HISTORY_BATCH, histories.size())));
            historyRepository.flush();
        }
    }

    private static final int HISTORY_BATCH = 500;

    private void apply(Match match) {
        Map<UUID, PlayerStatistics> statistics = match.getPlayers().stream()
                .map(player -> statisticsRepository.findById(player.getUser().getId())
                        .orElseGet(() -> new PlayerStatistics(player.getUser())))
                .collect(Collectors.toMap(PlayerStatistics::getUserId, Function.identity()));
        historyRepository.saveAll(rate(match, statistics, historyRepository::countByUserId));
        statisticsRepository.saveAll(statistics.values());
    }

    /**
     * Tinh Elo cua mot tran len {@code statistics} (da gom du nguoi trong tran) va tra ve lich su can luu.
     * {@code priorMatches} cho so tran da tinh Elo truoc tran nay cua tung nguoi (quyet dinh he so K).
     */
    private List<PlayerRatingHistory> rate(Match match, Map<UUID, PlayerStatistics> statistics,
                                           java.util.function.ToLongFunction<UUID> priorMatches) {
        List<MatchPlayer> team1 = playersOf(match, (short) 1);
        List<MatchPlayer> team2 = playersOf(match, (short) 2);
        BigDecimal team1Rating = teamAverage(team1, statistics);
        BigDecimal team2Rating = teamAverage(team2, statistics);
        BigDecimal expectedTeam1 = expectedScore(team1Rating, team2Rating);
        boolean team1Won = match.getResult().getWinningTeam() == 1;

        BigDecimal team1Delta = teamDelta(team1, team1Won ? BigDecimal.ONE : BigDecimal.ZERO, expectedTeam1, priorMatches);
        BigDecimal team2Delta = teamDelta(team2, team1Won ? BigDecimal.ZERO : BigDecimal.ONE,
                BigDecimal.ONE.subtract(expectedTeam1), priorMatches);
        List<PlayerRatingHistory> histories = new java.util.ArrayList<>();
        applyTeam(match, team1, statistics, team1Delta, histories);
        applyTeam(match, team2, statistics, team2Delta, histories);
        return histories;
    }

    private void applyTeam(Match match, List<MatchPlayer> players,
                           Map<UUID, PlayerStatistics> statistics, BigDecimal delta, List<PlayerRatingHistory> histories) {
        for (MatchPlayer player : players) {
            PlayerStatistics item = statistics.get(player.getUser().getId());
            BigDecimal oldRating = item.getRatingScore();
            BigDecimal newRating = oldRating.add(delta).max(RATING_FLOOR)
                    .setScale(2, RoundingMode.HALF_UP);
            BigDecimal actualChange = newRating.subtract(oldRating).setScale(2, RoundingMode.HALF_UP);
            item.setRatingScore(newRating);

            PlayerRatingHistory history = new PlayerRatingHistory();
            history.setUser(player.getUser());
            history.setMatch(match);
            history.setOldRating(oldRating);
            history.setNewRating(newRating);
            history.setChangeAmount(actualChange);
            history.setReason("ELO_CONFIRMED_MATCH");
            history.setCreatedAt(match.getResult().getConfirmedAt());
            histories.add(history);
        }
    }

    private static BigDecimal teamDelta(List<MatchPlayer> players, BigDecimal actual, BigDecimal expected,
                                        java.util.function.ToLongFunction<UUID> priorMatches) {
        BigDecimal averageK = players.stream()
                .map(player -> kFactor(priorMatches.applyAsLong(player.getUser().getId())))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(players.size()), 8, RoundingMode.HALF_UP);
        return averageK.multiply(actual.subtract(expected)).setScale(2, RoundingMode.HALF_UP);
    }

    static BigDecimal expectedScore(BigDecimal ownRating, BigDecimal opponentRating) {
        double exponent = opponentRating.subtract(ownRating).doubleValue() / 400.0;
        return BigDecimal.valueOf(1.0 / (1.0 + Math.pow(10.0, exponent)))
                .setScale(8, RoundingMode.HALF_UP);
    }

    static BigDecimal kFactor(long priorMatches) {
        return priorMatches > EXPERIENCED_MATCH_THRESHOLD ? EXPERIENCED_PLAYER_K : NEW_PLAYER_K;
    }

    private static BigDecimal teamAverage(List<MatchPlayer> players,
                                          Map<UUID, PlayerStatistics> statistics) {
        return players.stream()
                .map(player -> statistics.get(player.getUser().getId()).getRatingScore())
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(players.size()), 8, RoundingMode.HALF_UP);
    }

    private static List<MatchPlayer> playersOf(Match match, short teamNo) {
        return match.getPlayers().stream().filter(player -> player.getTeamNo() == teamNo).toList();
    }
}
