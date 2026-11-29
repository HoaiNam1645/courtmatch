import { CheckCircle2, Copy, Gift, Lock, Ticket } from 'lucide-react'
import { useState } from 'react'
import { AppHeader, BottomNav } from '../../app/AppLayout'
import { CONDITION_LABEL, discountLabel, fetchMyVouchers, fetchPublicVouchers } from '../../api/vouchers'
import { useApiResource } from '../../hooks/useApiResource'
import { formatCurrency } from '../../shared/utils'

function VoucherCard({ voucher, children, muted = false }) {
  const [copied, setCopied] = useState(false)
  async function copy() {
    try {
      await navigator.clipboard.writeText(voucher.code)
      setCopied(true)
    } catch {
      setCopied(false)
    }
  }
  return (
    <article className={`rounded-xl border p-5 ${muted ? 'border-stone-200 bg-stone-50' : 'border-emerald-100 bg-white shadow-[0_12px_34px_rgba(24,65,44,0.08)]'}`} data-testid={`voucher-card-${voucher.code}`}>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="text-base font-semibold text-emerald-950">{voucher.name}</p>
          <p className="mt-1 text-sm font-semibold text-emerald-700">{discountLabel(voucher, formatCurrency)}</p>
          {voucher.description && <p className="mt-1 text-xs font-medium leading-5 text-stone-500">{voucher.description}</p>}
          <p className="mt-1 text-xs font-medium text-stone-400">Hết hạn {new Date(voucher.validUntil).toLocaleDateString('vi-VN')}</p>
        </div>
        <button type="button" onClick={copy} className="inline-flex h-9 shrink-0 items-center gap-1.5 rounded-lg border border-emerald-200 px-3 font-mono text-xs font-bold text-emerald-800" aria-label={`Sao chép mã ${voucher.code}`}>
          {copied ? <CheckCircle2 className="size-3.5" /> : <Copy className="size-3.5" />}{voucher.code}
        </button>
      </div>
      {children}
    </article>
  )
}

/** Thanh tiến độ cho từng điều kiện chưa đạt: "Elo 1.020 / 1.300". */
function Progress({ unmet }) {
  const ratio = unmet.required > 0 ? Math.min(1, Math.max(0, unmet.actual / unmet.required)) : 0
  return (
    <div className="mt-3" data-testid={`voucher-progress-${unmet.code}`}>
      <div className="flex justify-between text-xs font-semibold text-stone-600">
        <span>{CONDITION_LABEL[unmet.code] ?? unmet.code}</span>
        <span>{unmet.actual.toLocaleString('vi-VN')} / {unmet.required.toLocaleString('vi-VN')}</span>
      </div>
      <div className="mt-1 h-2 overflow-hidden rounded-full bg-stone-200"><div className="h-full rounded-full bg-lime-400" style={{ width: `${Math.round(ratio * 100)}%` }} /></div>
    </div>
  )
}

function Section({ title, icon: Icon, children, testId }) {
  return (
    <section className="mt-7" data-testid={testId}>
      <h2 className="flex items-center gap-2 text-lg font-semibold text-emerald-950"><Icon className="size-5 text-emerald-700" />{title}</h2>
      <div className="mt-4 grid gap-4 md:grid-cols-2">{children}</div>
    </section>
  )
}

/** S10 — "Ưu đãi của tôi": dùng được ngay, sắp mở khoá (tiến độ từng điều kiện), đã dùng hoặc hết lượt. */
function VouchersPage({ user, onLogout }) {
  const mine = useApiResource(() => (user ? fetchMyVouchers() : Promise.resolve(null)), [user?.id])
  const publicList = useApiResource(() => (user ? Promise.resolve(null) : fetchPublicVouchers()), [user?.id])
  const vouchers = mine.data ?? []
  const usable = vouchers.filter((item) => item.status === 'active' && item.eligible)
  const locked = vouchers.filter((item) => item.status === 'active' && !item.eligible)
  const done = vouchers.filter((item) => item.status !== 'active')
  const loading = user ? mine.status === 'loading' : publicList.status === 'loading'
  const empty = user ? vouchers.length === 0 : (publicList.data ?? []).length === 0

  return (
    <main className="min-h-screen bg-[#f4f7f1] pb-28 text-emerald-950">
      <AppHeader user={user} onLogout={onLogout} />
      <section className="mx-auto max-w-[1000px] px-4 py-8 md:px-6">
        <p className="text-xs font-bold uppercase tracking-[0.15em] text-emerald-600">Ưu đãi</p>
        <h1 className="mt-2 text-3xl font-semibold">{user ? 'Ưu đãi của tôi' : 'Ưu đãi đang có'}</h1>
        <p className="mt-2 text-sm font-medium text-stone-500">Nhập mã ở bước đặt sân. Courtly chịu phần giảm, chủ sân vẫn nhận đủ giá sân.</p>
        {loading && <div className="mt-6 h-32 animate-pulse rounded-xl bg-emerald-100/60" />}
        {!loading && empty && <p className="mt-6 rounded-xl border border-dashed border-emerald-200 bg-white p-8 text-center text-sm font-medium text-stone-500" data-testid="vouchers-empty">Hiện chưa có ưu đãi nào. Ưu đãi mới sẽ được báo qua chuông thông báo.</p>}
        {!user && !loading && !empty && (
          <>
            <p className="mt-4 rounded-lg bg-amber-50 p-3 text-sm font-medium text-amber-900 ring-1 ring-amber-100"><a className="font-semibold underline" href="/login">Đăng nhập</a> để biết bạn đã đủ điều kiện dùng ưu đãi nào.</p>
            <Section title="Đang phát hành" icon={Gift} testId="vouchers-public">
              {publicList.data.map((voucher) => (
                <VoucherCard key={voucher.code} voucher={voucher}>
                  <p className="mt-3 text-xs font-semibold text-stone-600">{voucher.conditions.length ? `Điều kiện: ${voucher.conditions.join(', ')}` : 'Ai cũng dùng được'}</p>
                </VoucherCard>
              ))}
            </Section>
          </>
        )}
        {user && usable.length > 0 && <Section title="Dùng được ngay" icon={Ticket} testId="vouchers-usable">{usable.map((voucher) => <VoucherCard key={voucher.id} voucher={voucher}><a href="/" className="mt-3 inline-flex h-9 items-center rounded-lg bg-emerald-700 px-3 text-xs font-semibold text-white">Đặt sân và dùng mã</a></VoucherCard>)}</Section>}
        {user && locked.length > 0 && <Section title="Sắp mở khoá" icon={Lock} testId="vouchers-locked">{locked.map((voucher) => <VoucherCard key={voucher.id} voucher={voucher}>{voucher.unmet.map((unmet) => <Progress key={unmet.code} unmet={unmet} />)}</VoucherCard>)}</Section>}
        {user && done.length > 0 && <Section title="Đã dùng hoặc hết lượt" icon={CheckCircle2} testId="vouchers-done">{done.map((voucher) => <VoucherCard key={voucher.id} voucher={voucher} muted><p className="mt-3 text-xs font-semibold text-stone-500">{voucher.status === 'used' ? 'Bạn đã dùng ưu đãi này' : 'Đã hết lượt'}</p></VoucherCard>)}</Section>}
      </section>
      <BottomNav />
    </main>
  )
}

export default VouchersPage
