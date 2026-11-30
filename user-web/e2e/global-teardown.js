import { restoreSeedOwnerCommissions } from './helpers'

export default function globalTeardown() {
  restoreSeedOwnerCommissions()
}
