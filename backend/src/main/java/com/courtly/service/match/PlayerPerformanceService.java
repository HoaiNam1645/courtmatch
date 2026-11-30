package com.courtly.service.match;

import com.courtly.domain.match.MatchRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Dieu phoi pipeline 2.2.4-2.2.7 sau khi ket qua tran duoc xac nhan. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlayerPerformanceService {

    private final MatchRepository matchRepository;
    private final PlayerDataQualityService dataQualityService;
    private final PlayerStatisticsService statisticsService;
    private final PlayerRatingService ratingService;
    private final PlayerFeatureService featureService;

    @Transactional
    public void processConfirmedMatch(UUID matchId) {
        dataQualityService.evaluateConfirmedMatch(matchId);
        List<UUID> playerIds = matchRepository.findParticipantUserIds(matchId);
        statisticsService.recomputeUsers(playerIds);
        ratingService.applyConfirmedMatch(matchId);
        featureService.recomputeUsers(playerIds);
    }

    /** Doi soat hang dem; ghi thoi gian tung buoc de theo doi khi so tran tang. */
    @Transactional
    public void reconcileAll() {
        long start = System.currentTimeMillis();
        dataQualityService.reconcileAll();
        long quality = System.currentTimeMillis();
        statisticsService.reconcileAll();
        long statistics = System.currentTimeMillis();
        ratingService.reconcileAll();
        long rating = System.currentTimeMillis();
        featureService.reconcileAll();
        long end = System.currentTimeMillis();
        log.info("Doi soat phong do: chat luong {} ms, thong ke {} ms, Elo {} ms, dac trung {} ms, tong {} ms",
                quality - start, statistics - quality, rating - statistics, end - rating, end - start);
    }
}
