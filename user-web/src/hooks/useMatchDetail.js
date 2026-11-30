import { useCallback, useEffect, useRef, useState } from 'react'
import { fetchMatchDetail } from '../api/matches'

export function useMatchDetail(matchId) {
  const [state, setState] = useState({ status: 'loading', match: null, error: '' })
  const [tick, setTick] = useState(0)
  const silentRef = useRef(false)

  useEffect(() => {
    let ignore = false
    const silent = silentRef.current
    silentRef.current = false
    fetchMatchDetail(matchId).then((match) => {
      if (!ignore) setState({ status: 'success', match, error: '' })
    }).catch((error) => {
      if (!ignore && !silent) setState({ status: error?.status === 404 ? 'not-found' : 'error', match: null, error: error?.message ?? 'Không tải được trận đấu.' })
    })
    return () => { ignore = true }
  }, [matchId, tick])

  const reload = useCallback(() => {
    setState({ status: 'loading', match: null, error: '' })
    setTick((value) => value + 1)
  }, [])

  const refresh = useCallback(() => {
    silentRef.current = true
    setTick((value) => value + 1)
  }, [])

  return { ...state, reload, refresh }
}
