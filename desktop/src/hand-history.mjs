// Consume only the prefix selected by the viewer. Chip amounts cross the bridge as decimal strings.
export function replayAt(events, index) {
  const frame = { stacks: {}, pot: 0n, board: [], shown: {}, visibility: {}, statuses: {},
    payouts: {}, refunds: {}, categories: {}, pots: [], blinds: {}, dealt: [] };
  for (const event of events.slice(0, index + 1)) {
    frame.street = event.street;
    if (event.kind === 'OPEN') {
      frame.dealer = event.dealer;
      frame.dealt = event.dealt;
      for (const [id, chips] of Object.entries(event.stacks)) frame.stacks[id] = BigInt(chips);
    } else if (event.amount !== undefined) {
      const chips = BigInt(event.amount);
      frame.stacks[event.playerId] -= chips;
      frame.pot += chips;
      frame.statuses[event.playerId] = event.allIn ? 'ALL_IN' : event.kind;
      if (event.kind === 'SMALL_BLIND' || event.kind === 'BIG_BLIND') {
        frame.blinds[event.playerId] = event.kind;
      }
    } else if (event.kind === 'DEAL') {
      frame.board = event.board;
      for (const [id, state] of Object.entries(frame.statuses)) {
        if (state !== 'FOLD' && state !== 'ALL_IN') delete frame.statuses[id];
      }
    } else if (event.kind === 'AWARD') {
      frame.payouts = event.payouts;
      frame.refunds = event.refunds;
      frame.categories = { ...event.categories };
      frame.pots = event.pots;
      for (const id of Object.keys(frame.stacks)) {
        const payout = BigInt(event.payouts[id]);
        const refund = BigInt(event.refunds[id]);
        const creditedChips = payout + refund;
        frame.stacks[id] += creditedChips;
        frame.pot -= creditedChips;
      }
    } else if (event.cards || event.kind === 'MUCKED') {
      frame.visibility[event.playerId] = event.kind;
      if (event.cards) frame.shown[event.playerId] = event.cards;
      if (event.category) frame.categories[event.playerId] = event.category;
    }
  }
  return frame;
}

// Group adjacent events only: an all-in exposure can precede the remaining streets.
export function streetHistory(events) {
  const groups = [];
  let pot = 0n;
  for (const event of events) {
    const street = ['OPEN', 'SMALL_BLIND', 'BIG_BLIND'].includes(event.kind) ? 'blinds' : event.street;
    if (groups.at(-1)?.street !== street) groups.push({street, events:[], pot});
    const group = groups.at(-1);
    if (event.amount !== undefined) pot += BigInt(event.amount);
    group.events.push(event);
    if (event.kind === 'AWARD') pot = 0n;
    group.pot = pot;
  }
  return groups;
}

export function runoutEvents(events, boardSize) {
  const endsVisibleRunout = event => {
    const dealsLaterBoard = event.kind === 'DEAL' && event.board.length > boardSize;
    return dealsLaterBoard || event.kind === 'SHOWDOWN';
  };
  const end = events.findIndex(endsVisibleRunout);
  return end < 0 ? events : events.slice(0,end);
}
