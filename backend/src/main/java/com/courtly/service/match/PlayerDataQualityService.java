package com.courtly.service.match;

import com.courtly.common.enums.MatchDataSource;
import com.courtly.domain.match.Match;
import com.courtly.domain.match.MatchPlayer;
import com.courtly.domain.match.MatchRepository;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.time.Instant;
import java.util.UUID;
import java.util.Map;
import java.util.HashMap;
import java.util.ArrayList;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lam sach tran hop le va loai cac cap doi thu co dau hieu cay diem (2.2.4). */
@Service
@RequiredArgsConstructor
public class PlayerDataQualityService {

    public static final String PAIR_LIMIT_REASON = "PAIR_LIMIT_20_IN_7_DAYS";
    /** Tran nhap thu cong khong co booking: chi de tham khao, khong tinh Elo (Van de.docx muc 6). */
    public static final String MANUAL_MATCH_REASON = "MANUAL_MATCH_NOT_RATED";
    private static final int MAX_RATED_MEETINGS = 20;

    private final MatchRepository matchRepository;

    @Transactional
    public void evaluateConfirmedMatch(java.util.UUID matchId) {
        matchRepository.findConfirmedWithPlayers(matchId).ifPresent(match -> {
            evaluate(match);
            matchRepository.save(match);
        });
    }

    /** Tinh lai theo thu tu thoi gian de lan chay sau cho cung mot ket qua. */
    @Transactional
    public void reconcileAll() {
        List<Match> matches = matchRepository.findAllConfirmedWithPlayers();
        matches.stream()
                .filter(match -> PAIR_LIMIT_REASON.equals(match.getExclusionReason()))
                .forEach(match -> {
                    match.setExcludedFromRating(false);
                    match.setExclusionReason(null);
                });

        // Tinh trong bo nho theo dung thu tu tran (scheduledAt, createdAt), giong het countPriorRatedMeetings:
        // moi cap doi thu giu cac tran da tinh Elo truoc do, dem nhung tran trong 7 ngay truoc gio thi dau.
        Map<String, List<Match>> ratedByPair = new HashMap<>();
        for (Match match : matches) {
            if (match.isExcludedFromRating()) {
                continue;
            }
            if (match.getDataSource() == MatchDataSource.MANUAL) {
                match.setExcludedFromRating(true);
                match.setExclusionReason(MANUAL_MATCH_REASON);
                continue;
            }
            if (match.getScheduledAt() == null || match.getCreatedAt() == null) {
                continue;
            }
            List<String> pairs = opponentPairs(match);
            Instant windowStart = match.getScheduledAt().minus(7, ChronoUnit.DAYS);
            boolean exceeded = pairs.stream().anyMatch(pair -> ratedByPair.getOrDefault(pair, List.of()).stream()
                    .filter(prior -> !prior.getScheduledAt().isBefore(windowStart) && isBefore(prior, match))
                    .count() >= MAX_RATED_MEETINGS);
            if (exceeded) {
                match.setExcludedFromRating(true);
                match.setExclusionReason(PAIR_LIMIT_REASON);
                continue;
            }
            pairs.forEach(pair -> ratedByPair.computeIfAbsent(pair, key -> new ArrayList<>()).add(match));
        }
        matchRepository.saveAll(matches);
        matchRepository.flush();
    }

    private static boolean isBefore(Match prior, Match match) {
        return prior.getScheduledAt().isBefore(match.getScheduledAt())
                || (prior.getScheduledAt().equals(match.getScheduledAt()) && prior.getCreatedAt().isBefore(match.getCreatedAt()));
    }

    /** Cac cap (nguoi doi 1, nguoi doi 2), khong phan biet thu tu. */
    private static List<String> opponentPairs(Match match) {
        List<String> pairs = new ArrayList<>();
        for (MatchPlayer first : playersOf(match, (short) 1)) {
            for (MatchPlayer second : playersOf(match, (short) 2)) {
                UUID a = first.getUser().getId();
                UUID b = second.getUser().getId();
                pairs.add(a.compareTo(b) < 0 ? a + ":" + b : b + ":" + a);
            }
        }
        return pairs;
    }

    private void evaluate(Match match) {
        if (match.getDataSource() == MatchDataSource.MANUAL) {
            match.setExcludedFromRating(true);
            match.setExclusionReason(MANUAL_MATCH_REASON);
            return;
        }
        if (match.getScheduledAt() == null || match.getCreatedAt() == null) {
            return;
        }
        List<MatchPlayer> team1 = playersOf(match, (short) 1);
        List<MatchPlayer> team2 = playersOf(match, (short) 2);
        boolean exceeded = team1.stream().anyMatch(first -> team2.stream().anyMatch(second ->
                matchRepository.countPriorRatedMeetings(
                        first.getUser().getId(), second.getUser().getId(),
                        match.getScheduledAt().minus(7, ChronoUnit.DAYS),
                        match.getScheduledAt(), match.getCreatedAt()) >= MAX_RATED_MEETINGS));
        if (exceeded) {
            match.setExcludedFromRating(true);
            match.setExclusionReason(PAIR_LIMIT_REASON);
        } else if (PAIR_LIMIT_REASON.equals(match.getExclusionReason())) {
            match.setExcludedFromRating(false);
            match.setExclusionReason(null);
        }
    }

    private static List<MatchPlayer> playersOf(Match match, short teamNo) {
        return match.getPlayers().stream()
                .filter(player -> player.getTeamNo() == teamNo)
                .toList();
    }
}
