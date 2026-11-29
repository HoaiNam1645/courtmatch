package com.courtly.api.report;

import com.courtly.api.report.dto.CreatePlayerReportRequest;
import com.courtly.api.report.dto.PlayerReportResponse;
import com.courtly.service.review.PlayerReportService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** S8 - nguoi choi bao cao nguoi choi khac hoac danh gia doi tac minh nhan duoc. */
@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
public class PlayerReportController {

    private final PlayerReportService reportService;

    @GetMapping("/reasons")
    public ResponseEntity<PlayerReportResponse.Reasons> reasons() {
        return ResponseEntity.ok(reportService.reasons());
    }

    @PostMapping
    public ResponseEntity<PlayerReportResponse> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreatePlayerReportRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(reportService.create(UUID.fromString(jwt.getSubject()), request));
    }
}
