import { reactivateSeedVenues, restoreSeedOwnerCommissions } from './helpers'

export default function globalTeardown() {
  restoreSeedOwnerCommissions()
  reactivateSeedVenues()
}
