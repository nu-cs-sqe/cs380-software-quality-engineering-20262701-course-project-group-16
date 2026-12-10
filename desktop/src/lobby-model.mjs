export function emptySeats(capacity) {
  return Array.from({length: capacity}, () => ({accountId: '', name: '', buyIn: ''}));
}

export function occupy(seats, slot, {accountId, name}) {
  if (seats.some((seat, index) => seat.accountId === accountId && index !== slot)) {
    throw new Error('duplicate');
  }
  return {accountId, name, buyIn: seats[slot].buyIn};
}

export function lobbyEntries(seats, positions = seats.map((_, index) => index)) {
  return seats.flatMap(({accountId, buyIn}, slot) => accountId
    ? [{accountId, seat:positions[slot], ...(buyIn && {buyIn})}]
    : []);
}

export function choosePosition(positions, seats, slot, position) {
  const previous = positions.indexOf(position);
  if (previous < 0 || (previous !== slot && seats[previous].accountId)) return positions;
  const next = [...positions];
  next[previous] = positions[slot];
  next[slot] = position;
  return next;
}

export function minimumPlayerCount(seats) {
  return Math.max(1, seats.findLastIndex(seat => seat.accountId) + 1);
}

export { formatChips } from './locales.mjs';

export function availableProfiles(profiles, seats) {
  const names = new Set();
  const repeated = new Set();
  for (const {name} of profiles) {
    if (names.has(name)) repeated.add(name);
    names.add(name);
  }
  return profiles.filter(profile => !seats.some(seat => seat.accountId === profile.accountId))
    .map(({accountId, name}) => ({accountId, label: repeated.has(name) ? name + ' · ' + accountId : name}));
}

export function nextUnreadySeat(seats, count, current) {
  for (let offset = 1; offset < count; offset++) {
    const index = (current + offset) % count;
    if (!seats[index].buyIn) return index;
  }
  return current;
}
