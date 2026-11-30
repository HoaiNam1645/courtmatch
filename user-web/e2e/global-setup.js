import { reactivateSeedVenues, parkSeedOwnerCommissions } from './helpers'

/** S12: E2E công nợ không phụ thuộc hoa hồng có sẵn của chủ sân mẫu; trả lại ở global-teardown. */
export default function globalSetup() {
  parkSeedOwnerCommissions()
  reactivateSeedVenues()
}
