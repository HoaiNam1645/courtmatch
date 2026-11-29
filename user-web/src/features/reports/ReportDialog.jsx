import { useState } from 'react'
import { Flag, X } from 'lucide-react'
import { createReport, fetchReportReasons } from '../../api/reports'
import { useApiResource } from '../../hooks/useApiResource'
import { classNames } from '../../shared/utils'

/**
 * S8 — hộp thoại báo cáo dùng chung: người chơi (targetType = user) hoặc đánh giá đối tác (partner_review).
 * Quản trị viên xử lý ở màn báo cáo; người báo cáo được báo khi có kết luận.
 */
function ReportDialog({ targetType, targetId, targetName, onClose }) {
  const { status, data } = useApiResource(fetchReportReasons, [])
  const [reason, setReason] = useState('')
  const [description, setDescription] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [done, setDone] = useState(false)
  const reasons = status === 'success' ? (targetType === 'partner_review' ? data.partnerReview : data.user) : []
  const needsDescription = reasons.find((item) => item.code === reason)?.descriptionRequired

  async function submit() {
    if (!reason || busy) return
    setBusy(true)
    setError('')
    try {
      await createReport({ targetType, targetId, reason, description })
      setDone(true)
    } catch (failure) {
      setError(failure?.message ?? 'Không gửi được báo cáo, vui lòng thử lại.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="fixed inset-0 z-[1200] grid place-items-center bg-emerald-950/50 p-4" onMouseDown={onClose}>
      <section role="dialog" aria-modal="true" aria-label="Báo cáo" className="w-full max-w-md rounded-xl bg-white p-6 shadow-2xl" data-testid="report-dialog" onMouseDown={(event) => event.stopPropagation()}>
        <div className="flex items-start justify-between gap-3">
          <h2 className="flex items-center gap-2 text-lg font-semibold text-emerald-950"><Flag className="size-5 text-red-600" />{targetType === 'partner_review' ? 'Báo cáo đánh giá' : `Báo cáo ${targetName}`}</h2>
          <button type="button" aria-label="Đóng" className="grid size-9 place-items-center rounded-lg text-stone-500 hover:bg-stone-100" onClick={onClose}><X className="size-5" /></button>
        </div>
        {done ? (
          <div className="mt-4" data-testid="report-done">
            <p className="text-sm font-medium leading-6 text-stone-600">Đã gửi báo cáo. Quản trị viên sẽ xem xét và báo kết quả cho bạn qua thông báo.</p>
            <button type="button" className="mt-5 h-11 w-full rounded-lg bg-emerald-700 text-sm font-semibold text-white" onClick={onClose}>Đóng</button>
          </div>
        ) : (
          <>
            <p className="mt-2 text-sm font-medium leading-6 text-stone-500">Chọn lý do. Báo cáo sai sự thật có thể ảnh hưởng tới tài khoản của bạn.</p>
            <div className="mt-4 grid gap-2" role="radiogroup" aria-label="Lý do báo cáo">
              {reasons.map((item) => (
                <label key={item.code} className={classNames('flex cursor-pointer items-center gap-3 rounded-lg border px-3 py-2.5 text-sm font-semibold', reason === item.code ? 'border-emerald-500 bg-emerald-50 text-emerald-900' : 'border-stone-200 text-stone-700')}>
                  <input type="radio" name="report-reason" value={item.code} checked={reason === item.code} onChange={() => setReason(item.code)} />
                  {item.label}
                </label>
              ))}
            </div>
            <label className="mt-4 block text-sm font-semibold text-stone-700">Mô tả {needsDescription ? '(bắt buộc, ít nhất 10 ký tự)' : '(không bắt buộc)'}
              <textarea className="mt-2 w-full rounded-lg border border-stone-200 p-3 text-sm outline-none focus:border-emerald-500" rows={3} maxLength={1000} value={description} onChange={(event) => setDescription(event.target.value)} data-testid="report-description" />
            </label>
            {error && <p className="mt-3 rounded-md border border-red-200 bg-red-50 px-3 py-2 text-xs font-medium text-red-700" role="alert">{error}</p>}
            <button type="button" disabled={!reason || busy} className="mt-5 h-11 w-full rounded-lg bg-red-600 text-sm font-semibold text-white disabled:opacity-50" data-testid="report-submit" onClick={submit}>{busy ? 'Đang gửi...' : 'Gửi báo cáo'}</button>
          </>
        )}
      </section>
    </div>
  )
}

export { ReportDialog }
