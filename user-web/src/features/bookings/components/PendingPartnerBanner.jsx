import { useState } from 'react'
import { UserPlus, UsersRound, X } from 'lucide-react'
import { clearPendingPartner, MAX_PENDING_PARTNERS, readPendingPartners, removePendingPartner } from '../../../shared/session'

/**
 * Nhắc người chơi đang đặt sân để chơi cùng đối tác (B5). Tối đa 3 người (đánh đôi đủ 4 người);
 * bỏ từng người hoặc bỏ hết bất cứ lúc nào, thêm người từ danh sách đối tác đã kết nối.
 */
function PendingPartnerBanner({ onChange }) {
  const [partners, setPartners] = useState(() => readPendingPartners())
  if (partners.length === 0) return null
  const update = (next) => {
    setPartners(next)
    onChange?.(next)
  }
  return (
    <div className="rounded-xl border border-lime-300 bg-lime-50 px-4 py-3" role="status" data-testid="pending-partner">
      <div className="flex items-start justify-between gap-3">
        <p className="flex items-start gap-2 text-sm font-semibold text-emerald-950"><UsersRound className="mt-0.5 size-4 shrink-0 text-emerald-700" /><span>Bạn đang đặt sân để chơi cùng {partners.length} người. Chọn sân và khung giờ phù hợp; mỗi người sẽ được mời và trả lời riêng.</span></p>
        <button type="button" className="inline-flex h-8 shrink-0 items-center gap-1 rounded-lg border border-emerald-200 bg-white px-2.5 text-xs font-semibold text-emerald-800" data-testid="pending-partner-remove" onClick={() => { clearPendingPartner(); update([]) }}><X className="size-3.5" />Bỏ hết</button>
      </div>
      <ul className="mt-2 flex flex-wrap gap-2" data-testid="pending-partner-list">
        {partners.map((partner) => (
          <li key={partner.userId} className="inline-flex items-center gap-1 rounded-full bg-white py-1 pl-3 pr-1 text-xs font-semibold text-emerald-900 ring-1 ring-emerald-200" data-testid="pending-partner-name">
            {partner.name}
            <button type="button" aria-label={`Bỏ ${partner.name}`} className="grid size-6 place-items-center rounded-full text-stone-500 hover:bg-stone-100" onClick={() => update(removePendingPartner(partner.userId))}><X className="size-3" /></button>
          </li>
        ))}
        {partners.length < MAX_PENDING_PARTNERS && (
          <li><a href="/partners/connections" className="inline-flex h-8 items-center gap-1 rounded-full border border-dashed border-emerald-300 px-3 text-xs font-semibold text-emerald-700" data-testid="pending-partner-add"><UserPlus className="size-3.5" />Thêm người (đánh đôi cần 3)</a></li>
        )}
      </ul>
    </div>
  )
}

export { PendingPartnerBanner }
