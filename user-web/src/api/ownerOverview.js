/** S1 — số việc chủ sân cần xử lý ngay, cho trang Tổng quan. */

import { request } from './client'

export async function fetchOwnerOverview() {
  const data = await request('/api/v1/owner/overview')
  return {
    pendingRequests: Number(data.pendingRequests ?? 0),
    expiringRequests: Number(data.expiringRequests ?? 0),
    paymentsToConfirm: Number(data.paymentsToConfirm ?? 0),
    disputesAwaiting: Number(data.disputesAwaiting ?? 0),
    disputesExpiring: Number(data.disputesExpiring ?? 0),
    refundsToPay: Number(data.refundsToPay ?? 0),
    nextRefundRoute: data.nextRefundRoute ?? '/owner/disputes',
  }
}
