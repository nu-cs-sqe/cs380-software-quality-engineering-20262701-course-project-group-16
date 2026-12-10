import { useCallback, useEffect, useRef, useState } from 'react';
import { flushSync } from 'react-dom';
import { handoffGate, needsSettlement, publicSnapshot, sameTurn } from './table-state.mjs';

const PRIVATE_REQUESTS = new Set(['reveal', 'handoff', 'switchOwner']);

export function useTableRequests({
  initialGame, request, onEnd, soloAccount, onTurnChanged, onConcealed, onRevealed,
}) {
  const [snapshot, setSnapshot] = useState(() => publicSnapshot(initialGame));
  const [privateHand, setPrivateHand] = useState();
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState();
  const [failedSaveHand, setFailedSaveHand] = useState('');
  const lastAutoSave = useRef('');
  const latest = useRef(snapshot);
  const gate = useRef(handoffGate());
  const privatePending = useRef(false);
  const locked = useRef(false);
  const hiding = useRef(Promise.resolve());
  const mounted = useRef(false);
  const api = useRef({ request, onEnd });
  api.current = { request, onEnd };

  const clearPrivate = useCallback(() => {
    gate.current.conceal();
    privatePending.current = false;
    setPrivateHand(undefined);
  }, []);

  const adopt = useCallback(response => {
    if (!mounted.current) return;
    if (!sameTurn(latest.current, response)) {
      clearPrivate();
      onTurnChanged(response, latest.current.handId !== response.handId);
    }
    latest.current = publicSnapshot(response);
    setSnapshot(latest.current);
  }, [clearPrivate, onTurnChanged]);

  const concealLocally = useCallback(() => {
    flushSync(() => {
      clearPrivate();
      onConcealed(latest.current);
    });
  }, [clearPrivate, onConcealed]);

  const concealAndLockOwnerIfRequired = useCallback(() => {
    const shouldHide = !soloAccount || privatePending.current;
    concealLocally();
    if (!shouldHide) return;

    const hidden = api.current.request('hide');
    const pending = hidden.then(response => {
      if (hiding.current === pending && sameTurn(latest.current, response)) adopt(response);
    }).catch(() => {
      if (mounted.current && hiding.current === pending) {
        setFailure('hide');
      }
    });
    hiding.current = pending;
  }, [adopt, concealLocally, soloAccount]);

  useEffect(() => {
    mounted.current = true;
    const focusLost = concealAndLockOwnerIfRequired;
    const visibility = () => { if (document.hidden) concealAndLockOwnerIfRequired(); };
    window.addEventListener('table-conceal', focusLost);
    window.addEventListener('blur', focusLost);
    document.addEventListener('visibilitychange', visibility);
    return () => {
      mounted.current = false;
      gate.current.conceal();
      window.removeEventListener('table-conceal', focusLost);
      window.removeEventListener('blur', focusLost);
      document.removeEventListener('visibilitychange', visibility);
      if (privatePending.current) void api.current.request('hide').catch(() => {});
    };
  }, [concealAndLockOwnerIfRequired]);

  useEffect(() => {
    if (!privateHand) return;
    const { ticket, expiresAt } = privateHand;
    const timer = setTimeout(() => {
      if (gate.current.accepts(ticket, latest.current)) concealAndLockOwnerIfRequired();
    }, Math.max(0, expiresAt - performance.now()));
    return () => clearTimeout(timer);
  }, [concealAndLockOwnerIfRequired, privateHand]);

  const refresh = useCallback(async () => {
    const observed = latest.current;
    try {
      const response = await api.current.request('state');
      if (latest.current === observed) adopt(response);
    } catch {
      if (mounted.current && latest.current === observed) {
        setFailure('state');
      }
    }
  }, [adopt]);

  const showPrivateHand = useCallback((ticket, response, requestedAt) => {
    if (!sameTurn(ticket, response)) return false;
    // Count the time spent in transit against the display period.
    const expiresAt = requestedAt + response.validForMillis;
    if (!Number.isFinite(expiresAt) || expiresAt <= performance.now()) {
      concealAndLockOwnerIfRequired();
      return false;
    }
    adopt(response);
    setPrivateHand({ cards: response.hole, ticket, expiresAt });
    onRevealed();
    return true;
  }, [adopt, concealAndLockOwnerIfRequired, onRevealed]);

  const applyResponse = useCallback((op, ticket, response, requestedAt) => {
    if (op === 'end') {
      api.current.onEnd();
    } else if (op === 'reveal') {
      return showPrivateHand(ticket, response, requestedAt);
    } else {
      adopt(response);
    }
    return true;
  }, [adopt, showPrivateHand]);

  const execute = useCallback(async (op, fields = {}) => {
    if (locked.current) return false;
    locked.current = true;
    const turn = latest.current;
    if (op === 'act') {
      flushSync(() => {
        setBusy(true);
        clearPrivate();
      });
    } else if (op !== 'reveal') {
      clearPrivate();
    }
    const privateRequest = PRIVATE_REQUESTS.has(op);
    const ticket = gate.current.begin(turn);
    privatePending.current = privateRequest;
    const stillPrivate = () => gate.current.accepts(ticket, latest.current) && !document.hidden;
    const mayUseRequest = () => mounted.current && (!privateRequest || stillPrivate());

    setBusy(true);
    setFailure(undefined);
    if (op === 'settle') setFailedSaveHand('');
    try {
      await hiding.current;
      if (!mayUseRequest()) return false;
      const requestedAt = performance.now();
      const response = await api.current.request(op, {
        ...fields, handId: turn.handId, revision: turn.revision,
      });
      if (!mayUseRequest()) return false;
      return applyResponse(op, ticket, response, requestedAt);
    } catch {
      if (!mounted.current) return false;
      clearPrivate();
      await refresh();
      if (mounted.current) {
        if (op === 'settle') setFailedSaveHand(turn.handId);
        else setFailure(op);
      }
      return false;
    } finally {
      if (op !== 'reveal') privatePending.current = false;
      locked.current = false;
      if (mounted.current) setBusy(false);
    }
  }, [applyResponse, clearPrivate, refresh]);

  const attemptSettlement = useCallback(game => {
    if (locked.current || !needsSettlement(game, lastAutoSave.current)) return;
    lastAutoSave.current = game.handId;
    void execute('settle');
  }, [execute]);

  return {
    snapshot, hole: privateHand?.cards ?? [], busy, failure, failedSaveHand,
    concealLocally, concealAndLockOwnerIfRequired, execute, refresh, attemptSettlement,
    dismissFailure: () => setFailure(undefined),
  };
}
