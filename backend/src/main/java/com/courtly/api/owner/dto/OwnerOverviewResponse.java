package com.courtly.api.owner.dto;

/**
 * S1 - viec chu san can xu ly ngay, hien o trang Tong quan.
 *
 * @param pendingRequests      yeu cau dat san dang cho duyet
 * @param expiringRequests     trong so do, yeu cau con duoi 10 phut nua se tu het han
 * @param paymentsToConfirm    nguoi choi da bao tra tien, cho chu san xac nhan da nhan
 * @param disputesAwaiting     bao cao cua khach dang cho chu san giai trinh
 * @param disputesExpiring     trong so do, bao cao con duoi 6 gio nua het han giai trinh
 * @param refundsToPay         khoan hoan chu san con phai hoan truc tiep cho nguoi choi
 * @param nextRefundRoute      man xu ly khoan hoan cu nhat (bao cao hoac booking da huy); null khi khong co
 */
public record OwnerOverviewResponse(long pendingRequests, long expiringRequests, long paymentsToConfirm,
                                    long disputesAwaiting, long disputesExpiring, long refundsToPay,
                                    String nextRefundRoute) {
}
