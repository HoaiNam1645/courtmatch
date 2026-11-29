import { ChevronRight, Tag, Umbrella, Zap } from 'lucide-react'
import { discountLabel } from '../../../api/vouchers'
import { classNames, formatCurrency } from '../../../shared/utils'
import { SectionTitle } from './SectionTitle'

const TONES = [
  { wrap: 'bg-emerald-900 text-white', badge: 'bg-white/16 text-emerald-50', button: 'bg-white text-emerald-950', icon: Tag },
  { wrap: 'bg-gradient-to-br from-amber-200 via-amber-300 to-yellow-400 text-emerald-950', badge: 'bg-white/42 text-emerald-950', button: 'bg-white text-emerald-950', icon: Zap },
  { wrap: 'bg-emerald-950 text-white', badge: 'bg-white/16 text-emerald-50', button: 'bg-white text-emerald-950', icon: Umbrella },
]

/**
 * S10 — ưu đãi thật đang phát hành (trước đây là dữ liệu tĩnh trong home.json, không áp dụng được).
 * Không có voucher nào thì ẩn cả mục để không hứa ưu đãi không có thật.
 */
function PromoStrip({ vouchers = [] }) {
  if (!vouchers.length) return null

  return (
    <section className="mx-auto mt-10 max-w-[1680px] px-4 md:px-6 lg:px-8" data-testid="home-vouchers">
      <SectionTitle eyebrow="Ưu đãi cho người chơi" title="Đặt sân lợi hơn" action="Xem ưu đãi" icon={Zap} href="/uu-dai" />
      <div className="mt-5 grid gap-4 md:grid-cols-3">
        {vouchers.slice(0, 3).map((voucher, index) => {
          const meta = TONES[index % TONES.length]
          const Icon = meta.icon
          return (
            <article key={voucher.code} className={classNames('relative min-h-[190px] overflow-hidden rounded-lg p-6 shadow-[0_14px_34px_rgba(34,52,40,0.12)]', meta.wrap)} data-testid={`home-voucher-${voucher.code}`}>
              <div className="absolute -left-14 -bottom-16 size-56 rounded-full bg-white/10" />
              <div className="absolute right-5 top-5 grid size-10 place-items-center rounded-full bg-white/82 text-emerald-900 shadow-sm"><Icon className="size-5" /></div>
              <div className="relative z-10 pr-12">
                <span className={classNames('inline-flex rounded-lg px-3 py-2 text-xs font-semibold uppercase tracking-[0.08em]', meta.badge)}>{discountLabel(voucher, formatCurrency)}</span>
                <h3 className="mt-4 text-2xl font-semibold leading-tight">{voucher.name}</h3>
                <p className="mt-2 text-sm font-medium leading-6 opacity-90">{voucher.conditions.length ? `Điều kiện: ${voucher.conditions.join(', ')}` : 'Ai cũng dùng được'} · mã {voucher.code}</p>
                <a href="/uu-dai" className={classNames('mt-4 inline-flex items-center gap-2 rounded-lg px-5 py-3 text-sm font-semibold shadow-sm', meta.button)}>Xem điều kiện<ChevronRight className="size-4" /></a>
              </div>
            </article>
          )
        })}
      </div>
    </section>
  )
}

export { PromoStrip }
