import React, {useEffect, useRef, useState} from 'react';
import {CardBacks, PlayingCard} from './TableSurface.jsx';

// The engine checks the active account for every private request. Private cards
// live only in this component, never in a public snapshot or the action journal.
export default function OwnerHand({game, player, copy, request, execute, busy, solo, close}) {
  const [visible, setVisible] = useState(solo && document.hasFocus() && !document.hidden);
  const [inspection, setHolding] = useState();
  const [needsLogin, setNeedsLogin] = useState(false);
  const [error, setError] = useState('');
  const credential = useRef();
  const generation = useRef(0);
  const account = player.accountId;
  const authorized = account === game.privateOwner && !needsLogin;
  const fields = {handId:game.handId, revision:game.revision, accountId:account};
  const visibility = game.visibility[player.playerId];
  const seatOptions = game.seatOptions[player.playerId];
  const choice = seatOptions?.disclosure;
  const holding = inspection?.engineId === game.engineId && inspection.handId === game.handId
    && inspection.revision === game.revision && inspection.account === account ? inspection : undefined;

  function hide() {
    generation.current++;
    setHolding(undefined);
    setVisible(false);
    if (credential.current) credential.current.value = '';
  }
  useEffect(() => {
    const visibilityChange = () => { if (document.hidden) hide(); };
    window.addEventListener('blur', hide);
    window.addEventListener('table-conceal', hide);
    document.addEventListener('visibilitychange', visibilityChange);
    return () => {
      generation.current++;
      window.removeEventListener('blur', hide);
      window.removeEventListener('table-conceal', hide);
      document.removeEventListener('visibilitychange', visibilityChange);
    };
  }, []);
  useEffect(() => {
    if (!visible || !authorized || !seatOptions?.canInspect) return;
    const ticket = ++generation.current;
    const requestedAt = performance.now();
    let timer;
    request('inspect', fields).then(data => {
      if (ticket !== generation.current || document.hidden || !document.hasFocus()) return;
      if (data.engineId !== game.engineId || data.handId !== fields.handId
          || data.revision !== fields.revision) return;
      const remaining = data.validForMillis - (performance.now() - requestedAt);
      if (remaining <= 0) return;
      setHolding({ ...data, account });
      timer = setTimeout(hide, remaining);
    }).catch(err => {
      if (ticket !== generation.current) return;
      setHolding(undefined);
      if (err.code === 'AUTH_REQUIRED') setNeedsLogin(true);
      else setError(copy.cardAccessError);
    });
    return () => { generation.current++; clearTimeout(timer); };
  }, [visible, authorized, seatOptions?.canInspect, game.engineId, game.handId, game.revision, account, request]);

  async function unlock(event) {
    event.preventDefault();
    const fields = {accountId:account, password:credential.current.value};
    credential.current.value = '';
    if (await execute('switchOwner', fields)) {
      setNeedsLogin(false);
      setVisible(true);
      setError('');
    } else setError(copy.cardAccessError);
  }
  async function choose(choice) {
    if (await execute('disclose', {accountId:account, choice})) {
      setError('');
      close?.();
    } else setError(copy.cardAccessError);
  }
  if (!visibility) return null;
  return <section className="rr-owner-hand" aria-label={copy.personal}>
    <div><small>{copy.personal}</small><strong>{player.name}</strong></div>
    {!authorized ? <form onSubmit={unlock}>
      <label>{copy.password}<input type="password" required ref={credential} autoComplete="off"/></label>
      <button className="rr-secondary" disabled={busy}>{copy.signInSeat}</button>
    </form> : <>
      <div className="rr-pocket" data-testid={visible && holding ? 'private-hand' : undefined}>
        {visible && holding ? holding.cards.map((card,i) =>
          <PlayingCard key={i} card={card} copy={copy}/>) : <CardBacks/>}
      </div>
      <button type="button" className="rr-link" onClick={() => visible ? hide() : setVisible(true)}>
        {visible ? copy.hide : copy.inspect}</button>
      {choice && <div className="rr-owner-choices">
        <small>{choice === 'REQUIRED' ? copy.claimNote : holding?.deferred ? copy.queued : copy.privateDefault}</small>
        <button className="rr-secondary" type="button" disabled={busy}
          onClick={() => choose('SHOW')}>{choice === 'DEFERRED' ? copy.deferShow : copy.showCards}</button>
        <button className="rr-link" type="button" disabled={busy}
          onClick={() => choose('MUCK')}>{copy.muck}</button>
      </div>}
    </>}
    {error && <small role="alert">{error}</small>}
  </section>;
}
