import React, { useEffect, useRef, useState } from 'react';
import { PlayingCard, PotBreakdown } from './TableSurface.jsx';
import { chipText, RIVER_BOARD_SIZE, seatedNames } from './table-state.mjs';
import { replayAt, streetHistory } from './hand-history.mjs';
import OwnerHand from './OwnerHand.jsx';

export function ReviewDialog({ title, close, children, copy, wide }) {
  const ref = useRef();
  useEffect(() => {
    const dialog = ref.current;
    dialog.showModal();
    return () => dialog.close();
  }, []);
  return <dialog ref={ref} className={'rr-dialog' + (wide ? ' rr-history-dialog' : '')}
    aria-label={title} onCancel={event => { event.preventDefault(); close(); }}>
    <div className="rr-dialog-heading"><h2>{title}</h2>
      <button className="rr-x" type="button" aria-label={copy.close} onClick={close}>×</button></div>
    {children}
  </dialog>;
}

export function CardDecision({ game, initialId, request, execute, copy, busy, close }) {
  const [id, setId] = useState(initialId || '');
  const owners = game.players.filter(p => game.seatOptions[p.playerId]?.canInspect);
  const owner = owners.find(p => p.playerId === id);
  return <ReviewDialog title={copy.sharedCards} close={close} copy={copy}>
    {owner ? <OwnerHand key={owner.playerId} game={game} player={owner} copy={copy} request={request}
      execute={execute} busy={busy} close={close}/> :
      <div className="rr-seat-list">{owners.map(p => <button type="button" key={p.playerId}
        onClick={() => setId(p.playerId)}>{p.name}</button>)}</div>}
  </ReviewDialog>;
}

function eventText(event, names, copy, lang) {
  const name = names[event.playerId];
  const kind = copy[event.kind] || event.kind;
  const usesWagerTarget = event.target && ['BET', 'RAISE'].includes(event.kind);
  const displayedChips = usesWagerTarget ? event.target : event.amount;
  const amountText = displayedChips && BigInt(displayedChips) > 0n
    ? chipText(displayedChips, lang) : '';
  return [name, kind, amountText,
    event.allIn ? copy.ALL_IN : ''].filter(Boolean).join(' · ');
}

export function TableHistory({game, copy, lang}) {
  const journal = useRef();
  const following = useRef(true);
  useEffect(() => {
    if (following.current) journal.current.scrollTop = journal.current.scrollHeight;
  }, [game.handId, game.events.length]);
  const positions = game.events[0].positions;
  const names = Object.fromEntries(game.players.map(player => {
    const playerId = player.playerId;
    const name = player.name;
    const seatLabel = copy.seat + ' ' + (player.seat + 1);
    const position = positions[playerId];
    const label = [name, seatLabel, position].filter(Boolean).join(' · ');
    return [playerId, label];
  }));
  const streets = streetHistory(game.events);
  return <details className="rr-table-history" open>
    <summary>{copy.actionHistory}</summary>
    <div className="rr-history-streets" ref={journal} onScroll={({currentTarget: list}) => {
      following.current = list.scrollHeight - list.scrollTop <= list.clientHeight + 4;
    }}>{streets.map(({street, events, pot}, index) =>
      <details key={index} open={index === streets.length - 1}>
        <summary>{copy[street]} <span>{copy.pot} · {chipText(pot, lang)}</span></summary>
        <ol>{events.map((event, i) => <li key={i}>
          <span>{eventText(event, names, copy, lang)}</span>
          {(event.cards || event.board) && <span className="rr-review-cards">
            {(event.cards || event.board).map((card,j) => <PlayingCard key={j} card={card} copy={copy}/>)}
          </span>}
          {event.pots && <PotBreakdown pots={event.pots} players={game.players} copy={copy} lang={lang}/>}
          {event.refunds && game.players.filter(p => BigInt(event.refunds[p.playerId]) > 0n)
            .map(p => <small key={p.playerId}>{p.name} · {copy.refund} +{chipText(event.refunds[p.playerId], lang)}</small>)}
        </li>)}</ol>
      </details>)}</div>
  </details>;
}

function Replay({ hand, copy, lang }) {
  const [index, setIndex] = useState(0);
  const journal = useRef();
  useEffect(() => {
    const list = journal.current;
    list.scrollTop = list.scrollHeight;
  }, [index]);
  const { events } = hand;
  const frame = replayAt(events, index);
  const { players } = seatedNames(hand, lang);
  const names = Object.fromEntries(players.map(p => [p.playerId, p.name]));
  const streets = [...new Set(events.map(event => event.street))];
  return <>
    <div className="rr-replay-heading"><strong>{copy[frame.street]}</strong>
      <span>{copy.pot}　{chipText(frame.pot, lang)}</span></div>
    <nav className="rr-review-streets" aria-label={copy.streets}>{streets.map(street =>
      <button type="button" key={street} aria-current={frame.street === street ? 'step' : undefined}
        onClick={() => setIndex(events.findIndex(event => event.street === street))}>
        {copy[street]}</button>)}</nav>
    <div className="rr-board rr-review-board" aria-label={copy.board}>
      {Array.from({length:RIVER_BOARD_SIZE}, (_, i) => frame.board[i]
        ? <PlayingCard key={i} card={frame.board[i]} copy={copy}/>
        : <span key={i} className="rr-slot" aria-hidden="true"/>)}</div>
    <div className="rr-replay-controls">
      <button type="button" className="rr-secondary" disabled={index === 0}
        onClick={() => setIndex(index - 1)}>{copy.prevEvent}</button>
      <label>{copy.timeline} · {index + 1} / {events.length}
        <input type="range" min="0" max={events.length - 1} value={index}
          aria-label={copy.timeline} onChange={e => setIndex(Number(e.target.value))}/></label>
      <button type="button" className="rr-secondary" disabled={index === events.length - 1}
        onClick={() => setIndex(index + 1)}>{copy.nextEvent}</button>
    </div>
    <div className="rr-scroll"><table><thead><tr>
      {[copy.player, copy.tableChips, copy.cards, copy.payout, copy.refund].map(label =>
        <th key={label} scope="col">{label}</th>)}</tr></thead>
      <tbody>{players.map(p => <tr key={p.playerId}>
        <th scope="row">{p.name}<small>{[p.seat === frame.dealer && copy.roles.BTN,
          copy[frame.blinds[p.playerId]], frame.blinds[p.playerId] !== frame.statuses[p.playerId] && copy[frame.statuses[p.playerId]]]
          .filter(Boolean).join(' · ')}</small></th>
        <td>{chipText(frame.stacks[p.playerId], lang)}</td>
        <td>{frame.shown[p.playerId] ? <div className="rr-review-cards">
          {frame.shown[p.playerId].map((card, i) => <PlayingCard key={i} card={card} copy={copy}/>)}
        </div> : frame.dealt.includes(p.playerId) ? copy[frame.visibility[p.playerId] || 'HIDDEN'] : copy.notDealt}
          {frame.shown[p.playerId] && <small>{copy[frame.visibility[p.playerId]]}</small>}
          {frame.categories[p.playerId] && <small>{copy[frame.categories[p.playerId]]}</small>}</td>
        <td>{frame.payouts[p.playerId] === undefined ? '—' : chipText(frame.payouts[p.playerId], lang)}</td>
        <td>{frame.refunds[p.playerId] === undefined ? '—' : chipText(frame.refunds[p.playerId], lang)}</td>
      </tr>)}</tbody></table></div>
    {frame.pots.length > 0 && <PotBreakdown pots={frame.pots} players={players} copy={copy} lang={lang}/>}
    <ol ref={journal} className="rr-event-list" aria-label={copy.timeline}>
      {events.slice(0, index + 1).map((event, i) =>
        <li key={i} aria-current={i === index ? 'step' : undefined}>
          <span>{copy[event.street]}</span> {eventText(event, names, copy, lang)}</li>)}</ol>
  </>;
}

export function HandReview({ game, request, copy, lang, close }) {
  const [hands, setHands] = useState([]);
  const [handIndex, setHandIndex] = useState(0);
  const [error, setError] = useState(false);
  useEffect(() => {
    let mounted = true;
    request('history', { handId: game.handId, revision: game.revision }).then(({ hands }) => {
      if (mounted) { setHands(hands); setHandIndex(hands.length - 1); }
    }).catch(() => { if (mounted) setError(true); });
    return () => { mounted = false; };
  }, [game.handId, game.revision, request]);
  return <ReviewDialog title={copy.history} copy={copy} close={close} wide>
    {error && <p role="alert">{copy.historyError}</p>}
    {hands.length > 0 && <>
      <label>{copy.hand} <select value={handIndex} onChange={e => setHandIndex(Number(e.target.value))}>
        {hands.map((hand, i) => <option key={hand.handId} value={i}>{hand.number}</option>)}</select></label>
      <Replay key={hands[handIndex].handId} hand={hands[handIndex]} lang={lang} copy={copy}/>
    </>}
  </ReviewDialog>;
}
