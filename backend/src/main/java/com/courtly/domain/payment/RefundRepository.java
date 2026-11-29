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
}
