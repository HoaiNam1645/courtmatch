/* oxlint-disable react/only-export-components */
import { lazy } from 'react'
import { AppPage } from '../../app/router/RoutePage'

const VouchersPage = lazy(() => import('./VouchersPage'))

const voucherRoutes = [
  { path: '/uu-dai', element: <AppPage component={VouchersPage} /> },
]

export { voucherRoutes }
