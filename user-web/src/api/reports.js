/** S8 — người chơi báo cáo người chơi khác hoặc đánh giá đối tác mình nhận được. */

import { request } from './client'

export async function fetchReportReasons() {
  return request('/api/v1/reports/reasons')
}

export async function createReport({ targetType, targetId, reason, description = '' }) {
  return request('/api/v1/reports', {
    method: 'POST',
    body: { targetType, targetId, reason, description: description.trim() || null },
  })
}

/** Nhãn lý do cho màn quản trị (cùng danh mục với server; mã lạ thì hiện nguyên mã). */
export const REPORT_REASON_LABEL = {
  abuse: 'Xúc phạm, lăng mạ',
  cheating: 'Gian lận kết quả trận',
  no_show: 'Hẹn chơi nhưng không đến',
  harassment: 'Quấy rối',
  false_information: 'Sai sự thật',
  spam: 'Spam, quảng cáo',
  other: 'Lý do khác',
}
