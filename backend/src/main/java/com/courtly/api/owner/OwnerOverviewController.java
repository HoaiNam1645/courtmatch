package com.courtly.api.owner;

import com.courtly.api.owner.dto.OwnerOverviewResponse;
import com.courtly.service.owner.OwnerOverviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** S1 - so viec chu san can xu ly ngay, cho trang Tong quan. */
@RestController
@RequestMapping("/api/v1/owner/overview")
@RequiredArgsConstructor
public class OwnerOverviewController {

    private final OwnerOverviewService overviewService;

    @GetMapping
    public ResponseEntity<OwnerOverviewResponse> get(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(overviewService.get(OwnerVenueController.ownerId(jwt)));
    }
}
