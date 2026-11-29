package com.courtly.domain.payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.UUID;

@Repository
public interface RefundRepository extends JpaRepository<Refund, UUID> {

    /** S1 - so khoan hoan chu san con phai hoan truc tiep cho nguoi choi (chua bao da hoan). */
    @org.springframework.data.jpa.repository.Query("""
            SELECT count(r) FROM Refund r JOIN r.booking b JOIN b.venue v
            WHERE v.owner.id = :ownerId AND r.status = com.courtly.common.enums.RefundStatus.AWAITING_OWNER_REFUND
            """)
    long countAwaitingOwnerRefund(@org.springframework.data.repository.query.Param("ownerId") UUID ownerId);

    /** S1/S4 - khoan hoan cu nhat chu san con phai tra: [dispute_id hoac null, booking_id]. */
    @org.springframework.data.jpa.repository.Query(value = """
            SELECT CAST(r.dispute_id AS varchar) AS dispute_id, CAST(r.booking_id AS varchar) AS booking_id
            FROM refunds r JOIN bookings b ON b.id = r.booking_id JOIN venues v ON v.id = b.venue_id
            WHERE v.owner_id = :ownerId AND r.status = 'awaiting_owner_refund'
            ORDER BY r.created_at LIMIT 1
            """, nativeQuery = true)
    java.util.List<Object[]> findOldestAwaitingOwnerRefund(@org.springframework.data.repository.query.Param("ownerId") UUID ownerId);
}
