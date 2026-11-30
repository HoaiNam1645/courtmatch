package com.courtly.service.match;

import com.courtly.api.match.dto.CreateMatchRequest;
import com.courtly.api.match.dto.DisputeMatchRequest;
import com.courtly.api.match.dto.MatchGameRequest;
import com.courtly.api.match.dto.MatchPlayerOptionResponse;
import com.courtly.api.match.dto.MatchResponse;
import com.courtly.api.match.dto.MatchHistoryResponse;
import com.courtly.api.match.dto.RecordMatchResultRequest;
import com.courtly.common.PageResponse;
import com.courtly.common.enums.BookingStatus;
import com.courtly.common.enums.JoinedStatus;
import com.courtly.common.enums.MatchDataSource;
import com.courtly.common.enums.MatchStatus;
import com.courtly.common.enums.MatchType;
import com.courtly.common.enums.UserStatus;
import com.courtly.common.enums.VenueStatus;
import com.courtly.common.exception.ApiException;
import com.courtly.common.exception.ErrorCode;
import com.courtly.domain.account.User;
import com.courtly.domain.account.UserRepository;
import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingItem;
import com.courtly.domain.booking.BookingRepository;
import com.courtly.domain.match.Match;
import com.courtly.domain.match.MatchGame;
import com.courtly.domain.match.MatchGameRepository;
import com.courtly.domain.match.MatchPlayer;
import com.courtly.domain.match.MatchRepository;
import com.courtly.domain.match.MatchResult;
import com.courtly.domain.match.PlayerRatingHistoryRepository;
import com.courtly.domain.review.PartnerReviewRepository;
import com.courtly.domain.venue.Venue;
import com.courtly.domain.venue.VenueRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Thu thap va xac nhan ket qua tran dau (2.2.1-2.2.2). */
@Slf4j
@Service
@RequiredArgsConstructor
public class MatchService {

    private static final int AUTO_CONFIRM_HOURS = 72;
    private static final int DISPUTE_EXPIRY_DAYS = 7;

    private final com.courtly.service.notification.MatchNotifier matchNotifier;
    private final MatchRepository matchRepository;
    private final MatchGameRepository matchGameRepository;
    private final PlayerRatingHistoryRepository ratingHistoryRepository;
    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final VenueRepository venueRepository;
    private final MatchScoreValidator scoreValidator;
    private final PlayerPerformanceService performanceService;
    private final PartnerReviewRepository partnerReviewRepository;
    private final com.courtly.domain.matching.PlayerConnectionRepository connectionRepository;
    private final com.courtly.service.notification.VoucherNotifier voucherNotifier;

    @Transactional(readOnly = true)
    public PageResponse<MatchHistoryResponse> getHistory(UUID userId, String state,
                                                         int page, int size) {
        requireActiveUser(userId);
        String normalizedState = normalizeHistoryState(state);
        Page<UUID> ids = "pending".equals(normalizedState)
                ? matchRepository.findPendingHistoryIds(userId, PageRequest.of(page, size))
                : matchRepository.findHistoryIds(userId, historyStatuses(normalizedState),
                        PageRequest.of(page, size));
        if (ids.isEmpty()) {
            return PageResponse.from(ids, List.of());
        }

        List<UUID> orderedIds = ids.getContent();
        Map<UUID, Match> matches = matchRepository.findHistoryDetails(orderedIds).stream()
                .collect(java.util.stream.Collectors.toMap(Match::getId, item -> item));
        Map<UUID, List<MatchGame>> games = matchGameRepository
                .findByMatchIdInOrderByMatchIdAscGameNoAsc(orderedIds).stream()
                .collect(java.util.stream.Collectors.groupingBy(
                        item -> item.getMatch().getId(), java.util.LinkedHashMap::new,
                        java.util.stream.Collectors.toList()));
        Map<UUID, java.math.BigDecimal> ratingChanges = ratingHistoryRepository
                .findByUserIdAndMatchIdIn(userId, orderedIds).stream()
                .collect(java.util.stream.Collectors.toMap(
                        item -> item.getMatch().getId(),
                        com.courtly.domain.match.PlayerRatingHistory::getChangeAmount,
                        (first, latest) -> latest));

        List<MatchHistoryResponse> content = orderedIds.stream()
                .map(matches::get)
                .filter(java.util.Objects::nonNull)
                .map(match -> toHistoryResponse(match, games.getOrDefault(match.getId(), List.of()),
                        ratingChanges.get(match.getId()), userId))
                .toList();
        return PageResponse.from(ids, content);
    }

    @Transactional(readOnly = true)
    public PageResponse<MatchPlayerOptionResponse> searchParticipants(UUID userId, String query,
                                                                      int page, int size) {
        return searchParticipants(userId, query, null, page, size);
    }

    /**
     * S9 - co bookingId (tran ghi tu booking, tinh Elo): chi goi y nguoi dat, doi tac B cua booking (chua tu choi) va doi tac
     * da ket noi cua nguoi tao, dung quy tac khi luu tran. Khong co bookingId: tim moi nguoi choi nhu cu (tran thu cong).
     */
    @Transactional(readOnly = true)
    public PageResponse<MatchPlayerOptionResponse> searchParticipants(UUID userId, String query, UUID bookingId,
                                                                      int page, int size) {
        if (bookingId != null) {
            Booking booking = requireCompletedOwnBooking(userId, bookingId);
            java.util.Map<UUID, User> known = new java.util.LinkedHashMap<>();
            if (!booking.getUser().getId().equals(userId)) {
                known.put(booking.getUser().getId(), booking.getUser());
            }
            if (booking.getPartner() != null && !booking.getPartner().getId().equals(userId)
                    && booking.getPartnerStatus() != com.courtly.common.enums.BookingPartnerStatus.DECLINED) {
                known.put(booking.getPartner().getId(), booking.getPartner());
            }
            connectionRepository.findByUserAndStatus(userId, com.courtly.common.enums.ConnectionStatus.ACTIVE, PageRequest.of(0, 200))
                    .forEach(connection -> known.putIfAbsent(connection.getPartner().getId(), connection.getPartner()));
            String needle = query == null ? "" : java.text.Normalizer.normalize(query.trim().toLowerCase(), java.text.Normalizer.Form.NFD)
                    .replaceAll("\\p{M}", "");
            List<MatchPlayerOptionResponse> all = known.values().stream()
                    .filter(user -> user.getStatus() == com.courtly.common.enums.UserStatus.ACTIVE)
                    .filter(user -> needle.isEmpty() || java.text.Normalizer.normalize(user.getFullName().toLowerCase(), java.text.Normalizer.Form.NFD)
                            .replaceAll("\\p{M}", "").contains(needle))
                    .map(user -> new MatchPlayerOptionResponse(user.getId(), user.getFullName(), user.getAvatarUrl()))
                    .toList();
            int from = Math.min(page * size, all.size());
            List<MatchPlayerOptionResponse> slice = all.subList(from, Math.min(from + size, all.size()));
            return new PageResponse<>(slice, page, size, all.size(), (int) Math.ceil(all.size() / (double) size));
        }
        String keyword = query == null || query.isBlank() ? "%" : "%" + query.trim() + "%";
        Page<User> users = userRepository.searchActivePlayers(userId, keyword, PageRequest.of(page, size));
        return PageResponse.from(users, users.getContent().stream()
                .map(user -> new MatchPlayerOptionResponse(user.getId(), user.getFullName(), user.getAvatarUrl()))
                .toList());
    }

    @Transactional(readOnly = true)
    public MatchResponse getDetail(UUID userId, UUID matchId) {
        return toResponse(requireParticipantMatch(userId, matchId), userId);
    }

    @Transactional
    public MatchResponse create(UUID userId, CreateMatchRequest request) {
        Instant now = Instant.now();
        User creator = requireActiveUser(userId);
        validateTeams(request.matchType(), request.team1UserIds(), request.team2UserIds(), userId);
        Map<UUID, User> players = requirePlayers(request.team1UserIds(), request.team2UserIds());
        Booking booking = null;
        Venue venue;
        Instant scheduledAt;
        MatchDataSource source;
        if (request.bookingId() != null) {
            booking = requireCompletedOwnBooking(userId, request.bookingId());
            if (matchRepository.existsByBookingIdAndStatusNot(booking.getId(), MatchStatus.CANCELLED)) {
                throw ApiException.conflict(ErrorCode.MATCH_ALREADY_RECORDED,
                        "Booking này đã được ghi nhận thành trận đấu.", Map.of());
            }
            requireKnownPlayers(booking, userId, players.keySet());
            venue = booking.getVenue();
            scheduledAt = booking.getItems().stream()
                    .map(BookingItem::getStartTime)
                    .min(Comparator.naturalOrder())
                    .orElseThrow(() -> ApiException.badRequest(ErrorCode.MATCH_STATE_INVALID,
                            "Booking không có khung giờ chơi.", Map.of()));
            source = MatchDataSource.BOOKING;
        } else {
            if (request.scheduledAt() == null) {
                throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED,
                        "Cần nhập thời gian trận đấu.", Map.of("scheduledAt", "Không được để trống"));
            }
            scheduledAt = request.scheduledAt();
            venue = request.venueId() == null ? null : requireActiveVenue(request.venueId());
            source = MatchDataSource.MANUAL;
        }
        if (scheduledAt.isAfter(now)) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED,
                    "Chỉ ghi kết quả cho trận đã diễn ra.",
                    Map.of("scheduledAt", "Thời gian không được ở tương lai"));
        }

        Match match = new Match();
        match.setId(UUID.randomUUID());
        match.setBooking(booking);
        match.setVenue(venue);
        match.setMatchType(request.matchType());
        match.setScheduledAt(scheduledAt);
        match.setStatus(MatchStatus.SCHEDULED);
        match.setDataSource(source);
        match.setCreatedBy(creator);
        match.setCreatedAt(now);
        addPlayers(match, request.team1UserIds(), (short) 1, players, userId, now);
        addPlayers(match, request.team2UserIds(), (short) 2, players, userId, now);
        try {
            matchRepository.saveAndFlush(match);
        } catch (DataIntegrityViolationException exception) {
            if (booking != null) {
                throw ApiException.conflict(ErrorCode.MATCH_ALREADY_RECORDED,
                        "Booking này vừa được ghi nhận thành trận đấu.", Map.of());
            }
            throw exception;
        }
        matchNotifier.created(match, creator);
        return toResponse(match, userId);
    }

    @Transactional
    public MatchResponse recordResult(UUID userId, UUID matchId, RecordMatchResultRequest request) {
        Match match = requireParticipantMatch(userId, matchId);
        requireCreator(match, userId);
        if (match.getStatus() == MatchStatus.COMPLETED || match.getStatus() == MatchStatus.CANCELLED) {
            invalidState("Trận đã kết thúc nên không sửa được tỷ số.");
        }
        if (match.getScheduledAt() != null && match.getScheduledAt().isAfter(Instant.now())) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED,
                    "Chỉ ghi kết quả sau khi trận đã diễn ra.",
                    Map.of("games", "Trận đấu chưa đến thời gian thi đấu"));
        }
        short winningTeam = scoreValidator.validateAndFindWinner(request.games());
        match.getGames().clear();
        matchRepository.flush();
        replaceGames(match, request.games());
        MatchResult result = match.getResult();
        if (result == null) {
            result = new MatchResult(match, winningTeam);
            match.setResult(result);
        } else {
            result.setWinningTeam(winningTeam);
        }
        result.setRecordedBy(match.getCreatedBy());
        result.setConfirmedAt(null);
        result.setNote(null);
        Instant now = Instant.now();
        match.getPlayers().forEach(player -> {
            player.setResultConfirmedAt(player.getUser().getId().equals(userId) ? now : null);
            player.setResultDisputedAt(null);
        });
        match.setStatus(MatchStatus.SCHEDULED);
        matchRepository.flush();
        matchNotifier.resultRecorded(match, participant(match, userId).getUser());
        return toResponse(match, userId);
    }

    @Transactional
    public MatchResponse confirm(UUID userId, UUID matchId) {
        Match match = requireParticipantMatch(userId, matchId);
        if (match.getStatus() != MatchStatus.SCHEDULED || match.getResult() == null) {
            invalidState("Trận này không ở trạng thái chờ xác nhận.");
        }
        MatchPlayer current = participant(match, userId);
        if (current.getResultConfirmedAt() == null) {
            current.setResultConfirmedAt(Instant.now());
            current.setResultDisputedAt(null);
        }
        if (bothTeamsConfirmed(match)) {
            complete(match, Instant.now(), null);
        }
        matchRepository.saveAndFlush(match);
        if (match.getStatus() == MatchStatus.COMPLETED) {
            performanceService.processConfirmedMatch(matchId);
            // S7 - sau khi Elo da tinh xong moi bao, de noi dung co dung so diem thay doi.
            matchNotifier.confirmed(match, false);
            match.getPlayers().forEach(player -> voucherNotifier.checkPlayer(player.getUser().getId()));
        }
        return toResponse(match, userId);
    }

    @Transactional
    public MatchResponse dispute(UUID userId, UUID matchId, DisputeMatchRequest request) {
        Match match = requireParticipantMatch(userId, matchId);
        if (match.getStatus() != MatchStatus.SCHEDULED || match.getResult() == null) {
            invalidState("Trận này không còn nhận báo sai.");
        }
        MatchPlayer current = participant(match, userId);
        if (match.getCreatedBy() != null && match.getCreatedBy().getId().equals(userId)) {
            invalidState("Bạn là người ghi tỷ số; hãy sửa tỷ số thay vì báo sai.");
        }
        if (current.getResultConfirmedAt() != null) {
            invalidState("Bạn đã xác nhận kết quả này nên không báo sai được nữa.");
        }
        current.setResultConfirmedAt(null);
        current.setResultDisputedAt(Instant.now());
        match.setStatus(MatchStatus.DISPUTED);
        match.getResult().setNote(request.reason().trim());
        matchRepository.save(match);
        matchNotifier.disputed(match, current.getUser(), request.reason().trim());
        return toResponse(match, userId);
    }

    /**
     * S9 - nguoi bi ghi vao tran (khong phai nguoi tao) bao minh khong tham gia: tran huy, khong tinh thanh tich,
     * nhung nguoi con lai duoc bao. Tran da chot hoac da huy thi khong rut duoc.
     */
    @Transactional
    public void withdraw(UUID userId, UUID matchId) {
        Match match = requireParticipantMatch(userId, matchId);
        if (match.getCreatedBy() != null && match.getCreatedBy().getId().equals(userId)) {
            invalidState("Người tạo trận hãy dùng chức năng hủy trận.");
        }
        if (match.getStatus() == MatchStatus.COMPLETED || match.getStatus() == MatchStatus.CANCELLED) {
            invalidState("Trận đã chốt hoặc đã hủy nên không rút khỏi trận được.");
        }
        match.setStatus(MatchStatus.CANCELLED);
        matchRepository.save(match);
        matchNotifier.withdrawn(match, participant(match, userId).getUser());
    }

    @Transactional
    public void cancel(UUID userId, UUID matchId) {
        Match match = requireParticipantMatch(userId, matchId);
        requireCreator(match, userId);
        if (match.getStatus() == MatchStatus.COMPLETED
                || match.getStatus() == MatchStatus.CANCELLED
                || match.getResult() != null && match.getResult().getConfirmedAt() != null) {
            invalidState("Trận đã xác nhận hoặc đã hủy nên không hủy lại được.");
        }
        match.setStatus(MatchStatus.CANCELLED);
        matchRepository.save(match);
        matchNotifier.cancelled(match, participant(match, userId).getUser());
    }

    @Transactional
    public void autoConfirmOverdueMatches() {
        Instant now = Instant.now();
        List<Match> matches = matchRepository.findAwaitingConfirmationBefore(
                now.minus(AUTO_CONFIRM_HOURS, ChronoUnit.HOURS));
        for (Match match : matches) {
            boolean disputed = match.getPlayers().stream()
                    .anyMatch(player -> player.getResultDisputedAt() != null);
            if (disputed || match.getResult() == null) {
                continue;
            }
            match.getPlayers().forEach(player -> player.setResultConfirmedAt(now));
            complete(match, now, "Tự động xác nhận sau 72 giờ không có báo sai.");
            matchRepository.saveAndFlush(match);
            performanceService.processConfirmedMatch(match.getId());
            matchNotifier.confirmed(match, true);
            match.getPlayers().forEach(player -> voucherNotifier.checkPlayer(player.getUser().getId()));
        }
    }

    @Transactional
    public void cancelExpiredDisputes() {
        List<Match> matches = matchRepository.findDisputedBefore(
                Instant.now().minus(DISPUTE_EXPIRY_DAYS, ChronoUnit.DAYS));
        matches.forEach(match -> match.setStatus(MatchStatus.CANCELLED));
        matchRepository.saveAll(matches);
        matches.forEach(matchNotifier::expiredDispute);
    }

    /**
     * S9 - tran ghi tu booking duoc tinh Elo nen chi ghi voi nguoi lien quan: nguoi dat, doi tac B cua booking (chua tu choi)
     * hoac doi tac da ket noi cua nguoi tao. Chan viec gan nguoi la vao tran de cay Elo.
     */
    private void requireKnownPlayers(Booking booking, UUID creatorId, java.util.Set<UUID> playerIds) {
        java.util.List<String> strangers = new java.util.ArrayList<>();
        for (UUID playerId : playerIds) {
            boolean known = playerId.equals(creatorId)
                    || playerId.equals(booking.getUser().getId())
                    || booking.getPartner() != null && booking.getPartner().getId().equals(playerId)
                            && booking.getPartnerStatus() != com.courtly.common.enums.BookingPartnerStatus.DECLINED
                    || connectionRepository.existsByUserIdAndPartnerIdAndStatus(creatorId, playerId,
                            com.courtly.common.enums.ConnectionStatus.ACTIVE);
            if (!known) {
                strangers.add(playerId.toString());
            }
        }
        if (!strangers.isEmpty()) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED,
                    "Trận ghi từ booking chỉ gồm người chơi cùng trong booking hoặc đối tác đã kết nối với bạn.",
                    Map.of("players", "Người chơi chưa kết nối: " + String.join(", ", strangers)));
        }
    }

    private Booking requireCompletedOwnBooking(UUID userId, UUID bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy booking."));
        // S5 - doi tac B da tham gia cung ghi tran tu booking duoc.
        boolean acceptedPartner = booking.getPartner() != null && booking.getPartner().getId().equals(userId)
                && booking.getPartnerStatus() == com.courtly.common.enums.BookingPartnerStatus.ACCEPTED;
        if (!booking.getUser().getId().equals(userId) && !acceptedPartner) {
            throw ApiException.notFound("Không tìm thấy booking.");
        }
        if (booking.getStatus() != BookingStatus.COMPLETED) {
            invalidState("Chỉ booking đã hoàn thành mới có thể ghi kết quả.");
        }
        return booking;
    }

    private User requireActiveUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản."));
        if (user.getStatus() != UserStatus.ACTIVE || !userRepository.hasPlayerRole(userId)) {
            throw ApiException.forbidden(ErrorCode.FORBIDDEN, "Tài khoản không hoạt động.");
        }
        return user;
    }

    private Venue requireActiveVenue(UUID venueId) {
        Venue venue = venueRepository.findById(venueId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy sân."));
        if (venue.getStatus() != VenueStatus.ACTIVE) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED,
                    "Sân không hoạt động.", Map.of("venueId", "Sân không hoạt động"));
        }
        return venue;
    }

    private Map<UUID, User> requirePlayers(List<UUID> team1, List<UUID> team2) {
        Set<UUID> ids = new HashSet<>(team1);
        ids.addAll(team2);
        Map<UUID, User> players = new HashMap<>();
        userRepository.findAllById(ids).forEach(user -> players.put(user.getId(), user));
        if (players.size() != ids.size() || players.values().stream()
                .anyMatch(user -> user.getStatus() != UserStatus.ACTIVE
                        || !userRepository.hasPlayerRole(user.getId()))) {
            throw ApiException.badRequest(ErrorCode.MATCH_PLAYERS_INVALID,
                    "Danh sách người chơi có tài khoản không tồn tại hoặc không hoạt động.",
                    Map.of("players", "Kiểm tra lại người tham gia"));
        }
        return players;
    }

    private static void validateTeams(MatchType type, List<UUID> team1, List<UUID> team2,
                                      UUID creatorId) {
        int teamSize = type == MatchType.SINGLE ? 1 : 2;
        if (team1.size() != teamSize || team2.size() != teamSize) {
            throw ApiException.badRequest(ErrorCode.MATCH_PLAYERS_INVALID,
                    type == MatchType.SINGLE ? "Đánh đơn phải đúng 1 người mỗi đội."
                            : "Đánh đôi phải đúng 2 người mỗi đội.", Map.of("players", "Sai số người"));
        }
        List<UUID> all = new ArrayList<>(team1);
        all.addAll(team2);
        if (new HashSet<>(all).size() != all.size()) {
            throw ApiException.badRequest(ErrorCode.MATCH_PLAYERS_INVALID,
                    "Một người không thể xuất hiện ở cả hai đội.", Map.of("players", "Người chơi bị trùng"));
        }
        if (!all.contains(creatorId)) {
            throw ApiException.forbidden(ErrorCode.FORBIDDEN,
                    "Người tạo bắt buộc phải tham gia trận đấu.");
        }
    }

    private static void addPlayers(Match match, List<UUID> ids, short teamNo,
                                   Map<UUID, User> users, UUID creatorId, Instant now) {
        short position = 1;
        for (UUID id : ids) {
            MatchPlayer player = new MatchPlayer();
            player.setId(UUID.randomUUID());
            player.setMatch(match);
            player.setUser(users.get(id));
            player.setTeamNo(teamNo);
            player.setPositionNo(position++);
            player.setJoinedStatus(JoinedStatus.JOINED);
            player.setCreatedAt(now);
            match.getPlayers().add(player);
        }
    }

    private static void replaceGames(Match match, List<MatchGameRequest> requests) {
        for (MatchGameRequest request : requests) {
            MatchGame game = new MatchGame();
            game.setId(UUID.randomUUID());
            game.setMatch(match);
            game.setGameNo(request.gameNo().shortValue());
            game.setTeam1Score(request.team1Score());
            game.setTeam2Score(request.team2Score());
            match.getGames().add(game);
        }
    }

    private Match requireParticipantMatch(UUID userId, UUID matchId) {
        Match match = matchRepository.findById(matchId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy trận đấu."));
        if (match.getPlayers().stream().noneMatch(player -> player.getUser().getId().equals(userId))) {
            throw ApiException.notFound("Không tìm thấy trận đấu.");
        }
        return match;
    }

    private static MatchPlayer participant(Match match, UUID userId) {
        return match.getPlayers().stream()
                .filter(player -> player.getUser().getId().equals(userId))
                .findFirst()
                .orElseThrow();
    }

    private static void requireCreator(Match match, UUID userId) {
        if (match.getCreatedBy() == null || !match.getCreatedBy().getId().equals(userId)) {
            throw ApiException.forbidden(ErrorCode.FORBIDDEN,
                    "Chỉ người tạo trận mới được thực hiện thao tác này.");
        }
    }

    private static boolean bothTeamsConfirmed(Match match) {
        return match.getPlayers().stream().anyMatch(p -> p.getTeamNo() == 1 && p.getResultConfirmedAt() != null)
                && match.getPlayers().stream().anyMatch(p -> p.getTeamNo() == 2 && p.getResultConfirmedAt() != null);
    }

    private static void complete(Match match, Instant now, String note) {
        match.setStatus(MatchStatus.COMPLETED);
        match.getResult().setConfirmedAt(now);
        if (note != null) {
            match.getResult().setNote(note);
        }
    }

    private MatchResponse toResponse(Match match, UUID currentUserId) {
        MatchResult result = match.getResult();
        MatchPlayer current = participant(match, currentUserId);
        boolean hasResult = result != null;
        boolean pending = match.getStatus() == MatchStatus.SCHEDULED && hasResult;
        boolean creator = match.getCreatedBy() != null
                && match.getCreatedBy().getId().equals(currentUserId);
        boolean canRecordResult = creator
                && (match.getStatus() == MatchStatus.SCHEDULED
                    || match.getStatus() == MatchStatus.DISPUTED);
        Set<UUID> reviewedUserIds = match.getStatus() == MatchStatus.COMPLETED
                ? new HashSet<>(partnerReviewRepository.findReviewedUserIds(
                        currentUserId, match.getId()))
                : Set.of();
        return new MatchResponse(match.getId(),
                match.getBooking() == null ? null : match.getBooking().getId(),
                match.getMatchType(), match.getStatus(), match.getDataSource(), match.getScheduledAt(),
                match.getVenue() == null ? null : new MatchResponse.Venue(match.getVenue().getId(),
                        match.getVenue().getName(), match.getVenue().getAddress()),
                playersOf(match, (short) 1, reviewedUserIds),
                playersOf(match, (short) 2, reviewedUserIds),
                match.getGames().stream().sorted(Comparator.comparingInt(MatchGame::getGameNo))
                        .map(game -> new MatchResponse.Game(game.getGameNo(), game.getTeam1Score(),
                                game.getTeam2Score())).toList(),
                result == null ? null : result.getWinningTeam(),
                result == null ? null : result.getConfirmedAt(),
                result == null ? null : result.getNote(),
                canRecordResult,
                canRecordResult && hasResult,
                creator
                        && match.getStatus() != MatchStatus.COMPLETED && match.getStatus() != MatchStatus.CANCELLED,
                pending && current.getResultConfirmedAt() == null,
                // Gop y #5: nguoi ghi ty so (nguoi tao) va nguoi da xac nhan khong bao sai; nguoi tao sua ty so thay vi bao sai.
                pending && !creator && current.getResultConfirmedAt() == null,
                // S9 - nguoi bi ghi vao tran (khong phai nguoi tao) rut duoc khi tran chua chot va chua huy.
                !creator && match.getStatus() != MatchStatus.COMPLETED && match.getStatus() != MatchStatus.CANCELLED,
                disputeExpiresAt(match));
    }

    /** Gop y #6: tran dang tranh chap tu huy sau DISPUTE_EXPIRY_DAYS ke tu lan bao sai som nhat. */
    private static Instant disputeExpiresAt(Match match) {
        if (match.getStatus() != MatchStatus.DISPUTED) {
            return null;
        }
        return match.getPlayers().stream().map(MatchPlayer::getResultDisputedAt).filter(java.util.Objects::nonNull)
                .min(Comparator.naturalOrder()).map(at -> at.plus(DISPUTE_EXPIRY_DAYS, ChronoUnit.DAYS)).orElse(null);
    }

    private static List<MatchResponse.Player> playersOf(
            Match match, short teamNo, Set<UUID> reviewedUserIds) {
        return match.getPlayers().stream().filter(player -> player.getTeamNo() == teamNo)
                .sorted(Comparator.comparing(MatchPlayer::getPositionNo,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .map(player -> new MatchResponse.Player(player.getUser().getId(),
                        player.getUser().getFullName(), player.getUser().getAvatarUrl(),
                        player.getResultConfirmedAt() != null, player.getResultDisputedAt() != null,
                        reviewedUserIds.contains(player.getUser().getId())))
                .toList();
    }

    private static MatchHistoryResponse toHistoryResponse(
            Match match, List<MatchGame> games, java.math.BigDecimal ratingChange,
            UUID currentUserId) {
        MatchPlayer current = participant(match, currentUserId);
        MatchResult result = match.getResult();
        return new MatchHistoryResponse(
                match.getId(), match.getMatchType(), match.getStatus(), match.getDataSource(),
                match.getScheduledAt(),
                match.getVenue() == null ? null : new MatchHistoryResponse.Venue(
                        match.getVenue().getId(), match.getVenue().getName(),
                        match.getVenue().getAddress()),
                historyPlayers(match, (short) 1), historyPlayers(match, (short) 2),
                games.stream().map(game -> new MatchHistoryResponse.Game(
                        game.getGameNo(), game.getTeam1Score(), game.getTeam2Score())).toList(),
                result == null ? null : result.getWinningTeam(), ratingChange,
                result != null && match.getStatus() == MatchStatus.SCHEDULED
                        && current.getResultConfirmedAt() == null);
    }

    private static List<MatchHistoryResponse.Player> historyPlayers(Match match, short teamNo) {
        return match.getPlayers().stream()
                .filter(player -> player.getTeamNo() == teamNo)
                .sorted(Comparator.comparing(MatchPlayer::getPositionNo,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .map(player -> new MatchHistoryResponse.Player(
                        player.getUser().getId(), player.getUser().getFullName(),
                        player.getUser().getAvatarUrl(), player.getResultConfirmedAt() != null,
                        player.getResultDisputedAt() != null))
                .toList();
    }

    private static String normalizeHistoryState(String rawState) {
        String state = rawState == null ? "all" : rawState.trim().toLowerCase();
        if (!Set.of("all", "pending", "scheduled", "completed", "disputed", "cancelled")
                .contains(state)) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED,
                    "Trạng thái lọc lịch sử không hợp lệ.",
                    Map.of("state", "Chỉ chấp nhận all, pending, scheduled, completed, disputed, cancelled"));
        }
        return state;
    }

    private static List<MatchStatus> historyStatuses(String state) {
        return switch (state) {
            case "all" -> List.of(MatchStatus.SCHEDULED, MatchStatus.COMPLETED,
                    MatchStatus.DISPUTED, MatchStatus.CANCELLED);
            case "scheduled" -> List.of(MatchStatus.SCHEDULED);
            case "completed" -> List.of(MatchStatus.COMPLETED);
            case "disputed" -> List.of(MatchStatus.DISPUTED);
            case "cancelled" -> List.of(MatchStatus.CANCELLED);
            default -> throw new IllegalArgumentException("Pending history uses a dedicated query");
        };
    }

    private static void invalidState(String message) {
        throw ApiException.conflict(ErrorCode.MATCH_STATE_INVALID, message, Map.of());
    }
}
