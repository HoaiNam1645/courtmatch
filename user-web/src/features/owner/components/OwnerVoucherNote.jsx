import { Ticket } from 'lucide-react'
import { formatCurrency } from '../../../shared/utils'

/** Đổi thông tin voucher từ API (S6) sang dạng giao diện; null khi booking không dùng voucher. */
export function toOwnerVoucher(voucher) {
  if (!voucher) return null
  return { code: voucher.code, name: voucher.name ?? '', discountAmount: Number(voucher.discountAmount ?? 0), playerPays: Number(voucher.playerPays ?? 0) }
}

/**
 * S6 — booking dùng voucher: chủ sân cần biết khách trả ít hơn giá sân là đúng, phần giảm do Courtly bù.
 * Hiện ở yêu cầu đặt sân, chi tiết booking và chi tiết thanh toán để chủ sân không từ chối nhầm vì "trả thiếu".
 */
function OwnerVoucherNote({ voucher }) {
  if (!voucher) return null
  return (
    <p className="mt-2 flex items-start gap-2 rounded-lg bg-lime-50 px-3 py-2 text-xs font-semibold leading-5 text-emerald-900 ring-1 ring-lime-200" data-testid="owner-voucher-note">
      <Ticket className="mt-0.5 size-3.5 shrink-0" />
      <span>Voucher {voucher.code}: khách trả {formatCurrency(voucher.playerPays)}, Courtly bù {formatCurrency(voucher.discountAmount)} cho bạn (trừ vào công nợ hoa hồng).</span>
    </p>
  )
}

export { OwnerVoucherNote }
