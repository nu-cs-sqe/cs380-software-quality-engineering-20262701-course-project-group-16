import test from 'node:test';
import assert from 'node:assert/strict';
import { replayAt, runoutBoardSizes, runoutEvents, runoutView, streetHistory } from '../src/hand-history.mjs';

test('unit | rewinding an award and a voluntary show restores the public information at that step', () => {
  const cards = [{ rank: 'ACE', suit: 'CLUBS' }, { rank: 'KING', suit: 'SPADES' }];
  const events = [
    { kind: 'OPEN', stacks: { a: '9007199254740993', b: '20' }, dealer: 0, dealt: ['a','b'] },
    { kind: 'SMALL_BLIND', playerId: 'a', amount: '10' },
    { kind: 'BIG_BLIND', playerId: 'b', amount: '20' },
    { kind: 'FOLD', playerId: 'a', amount: '0' },
    { kind: 'SHOWDOWN' },
    { kind: 'AWARD', payouts: { a: '0', b: '20' }, refunds: { a: '0', b: '10' },
      categories: {}, pots: [{ b: '20' }] },
    { kind: 'VOLUNTARILY_SHOWN', playerId: 'a', cards },
    { kind: 'MUCKED', playerId: 'b' },
  ];
  assert.deepEqual(replayAt(events, 7).shown, { a: cards });
  assert.equal(replayAt(events, 7).statuses.a, 'FOLD');
  assert.equal(replayAt(events, 7).visibility.b, 'MUCKED');
  assert.deepEqual(replayAt(events, 5).shown, {});
  assert.equal(replayAt(events, 5).stacks.b, 30n);
  assert.equal(replayAt(events, 4).pot, 30n);
  assert.deepEqual(replayAt(events, 4).payouts, {});
  assert.deepEqual(replayAt(events, 4).pots, []);
  assert.deepEqual(replayAt(events, 7).pots, [{ b: '20' }]);
  assert.deepEqual(replayAt(events, 1).blinds, { a: 'SMALL_BLIND' });
  assert.equal(replayAt(events, 0).dealer, 0);
  assert.equal(replayAt(events, 0).stacks.a, 9007199254740993n);
});

test('unit | every all-in replay step conserves chips and reveals only the board dealt so far', () => {
  const pockets = {
    a: [{rank:'ACE',suit:'HEARTS'},{rank:'ACE',suit:'CLUBS'}],
    b: [{rank:'KING',suit:'DIAMONDS'},{rank:'KING',suit:'SPADES'}],
    c: [{rank:'QUEEN',suit:'HEARTS'},{rank:'QUEEN',suit:'SPADES'}],
  };
  const board = [
    {rank:'SEVEN',suit:'CLUBS'}, {rank:'FOUR',suit:'SPADES'}, {rank:'TWO',suit:'DIAMONDS'},
    {rank:'EIGHT',suit:'HEARTS'}, {rank:'NINE',suit:'CLUBS'},
  ];
  const pots = [{a:'150'},{b:'100'}];
  const events = [
    {kind:'OPEN', dealer:0, stacks:{a:'50',b:'100',c:'150'}, dealt:['a','b','c']},
    {kind:'SMALL_BLIND', playerId:'b', amount:'10'}, {kind:'BIG_BLIND', playerId:'c', amount:'20'},
    {kind:'RAISE', playerId:'a', amount:'50', target:'50', allIn:true},
    {kind:'RAISE', playerId:'b', amount:'90', target:'100', allIn:true},
    {kind:'CALL', playerId:'c', amount:'80', target:'100'},
    ...Object.entries(pockets).map(([id,cards]) => ({kind:'SHOWDOWN_REVEALED',playerId:id,cards})),
    ...['FLOP','TURN','RIVER'].map((street,i) => ({kind:'DEAL',street,board:board.slice(0,i+3)})),
    {kind:'SHOWDOWN', street:'SHOWDOWN'},
    {kind:'AWARD', street:'SHOWDOWN', pots, payouts:{a:'150',b:'100',c:'0'},
      refunds:{a:'0',b:'0',c:'0'}, categories:{a:'ONE_PAIR',b:'ONE_PAIR'}},
  ].map(event => ({street:'PREFLOP', ...event}));
  for (let index = 0; index < events.length; index++) {
    const frame = replayAt(events,index);
    const chipsInPlay = Object.values(frame.stacks)
      .reduce((total, stack) => total + stack, frame.pot);
    assert.equal(chipsInPlay, 300n);
  }
  assert.equal(replayAt(events,3).pot,80n);
  assert.deepEqual(replayAt(events,5).shown,{});
  assert.deepEqual(replayAt(events,6).shown,{a:pockets.a});
  assert.deepEqual(replayAt(events,8).board,[]);
  assert.deepEqual(replayAt(events,8).shown,pockets);
  assert.deepEqual([9,10,11].map(i => replayAt(events,i).board.length),[3,4,5]);
  assert.deepEqual(replayAt(events,12).categories,{});
  assert.deepEqual(replayAt(events,13).pots,pots);
  assert.deepEqual(replayAt(events,13).stacks,{a:150n,b:100n,c:50n});
});

test('unit | inline history groups blinds and preserves the pot at each street boundary', () => {
  const events = [
    {kind:'OPEN'}, {kind:'SMALL_BLIND',amount:'10'}, {kind:'BIG_BLIND',amount:'20'},
    {street:'PREFLOP',kind:'CALL',amount:'10'}, {street:'FLOP',kind:'DEAL',board:[]},
    {street:'FLOP',kind:'BET',amount:'40'}, {street:'FLOP',kind:'FOLD',amount:'0'},
    {street:'SHOWDOWN',kind:'AWARD',pots:[{a:'40'}],refunds:{a:'40'}},
    {street:'SHOWDOWN',kind:'VOLUNTARILY_SHOWN',cards:[]}
  ];
  const streets = streetHistory(events);
  assert.deepEqual(streets.flatMap(group => group.events),events);
  assert.deepEqual(streets.map(group => [group.street,group.pot]),
    [['blinds',30n],['PREFLOP',40n],['FLOP',80n],['SHOWDOWN',0n]]);
});

test('unit | a deferred folded show cannot enter the live runout presentation early', () => {
  const events = [{kind:'SHOWDOWN_REVEALED'}, {kind:'DEAL',board:[1,2,3]},
    {kind:'DEAL',board:[1,2,3,4]}, {kind:'DEAL',board:[1,2,3,4,5]},
    {kind:'SHOWDOWN'}, {kind:'VOLUNTARILY_SHOWN'}];
  for (const [count,size] of [0,3,4,5].entries()) {
    assert.deepEqual(runoutEvents(events,size),events.slice(0,count+1));
  }
});

test('unit | runout starts at the visible board and includes only later street sizes', () => {
  const board = ['2C', '3D', '4S', '5D', '6S'];
  const events = [3, 4, 5].map(size => ({ kind: 'DEAL', board: board.slice(0, size) }));
  for (const [visible, expected] of [[0, [0, 3, 4, 5]], [3, [3, 4, 5]], [4, [4, 5]], [5, [5]]]) {
    assert.deepEqual(runoutBoardSizes(events, visible), expected);
  }
});

test('integration | a runout frame replays the visible street and hides the paid outcome', () => {
  const players = [
    {playerId:'a', status:'ACTIVE'},
    {playerId:'b', status:'ELIMINATED'},
    {playerId:'c', status:'ACTIVE'},
  ];
  const events = [
    {kind:'OPEN', street:'PREFLOP', stacks:{a:'10', b:'10', c:'5'}, dealt:['a','b','c']},
    {kind:'RAISE', street:'PREFLOP', playerId:'a', amount:'10', allIn:true},
    {kind:'CALL', street:'PREFLOP', playerId:'b', amount:'10', allIn:true},
    {kind:'FOLD', street:'PREFLOP', playerId:'c', amount:'0'},
    {kind:'DEAL', street:'FLOP', board:['2C','3D','4S']},
    {kind:'DEAL', street:'TURN', board:['2C','3D','4S','5D']},
    {kind:'DEAL', street:'RIVER', board:['2C','3D','4S','5D','6S']},
    {kind:'SHOWDOWN', street:'SHOWDOWN'},
    {kind:'VOLUNTARILY_SHOWN', street:'SHOWDOWN', playerId:'c', cards:['4D','5H']},
  ];
  const game = {events, players, paid:true, result:{winners:['a']}};
  const frame = runoutView(game, 3);
  assert.equal(frame.phase, 'FLOP');
  assert.deepEqual(frame.board, events[4].board);
  assert.deepEqual(frame.players.map(seat => seat.status), ['ALL_IN','ALL_IN','FOLDED']);
  assert.deepEqual(frame.players.map(seat => seat.stack), ['0','0','5']);
  assert.deepEqual(frame.shown, {});
  assert.equal(frame.pot, '20');
  assert.equal(frame.paid, false);
  assert.equal(frame.result, '');
});
