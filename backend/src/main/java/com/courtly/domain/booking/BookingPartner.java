package com.courtly.domain.booking;

import com.courtly.common.enums.BookingPartnerStatus;
import com.courtly.domain.account.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Nguoi choi cung trong booking (toi da 3, de danh doi du 4 nguoi); moi nguoi duoc moi va tra loi rieng. */
@Entity
@Table(name = "booking_partners")
@Getter
@Setter
@NoArgsConstructor
public class BookingPartner {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** Thu tu moi (1..3); nguoi thu nhat la dong doi mac dinh khi ghi tran doi. */
    @Column(name = "position", nullable = false)
    private short position;

    @Column(name = "status", nullable = false, length = 20)
    private BookingPartnerStatus status = BookingPartnerStatus.INVITED;

    @Column(name = "responded_at")
    private Instant respondedAt;

    @Column(name = "decline_reason", length = 300)
    private String declineReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public BookingPartner(Booking booking, User user, short position) {
        this.id = UUID.randomUUID();
        this.booking = booking;
        this.user = user;
        this.position = position;
    }

    public boolean isDeclined() {
        return status == BookingPartnerStatus.DECLINED;
    }

    public boolean isAccepted() {
        return status == BookingPartnerStatus.ACCEPTED;
    }
}
