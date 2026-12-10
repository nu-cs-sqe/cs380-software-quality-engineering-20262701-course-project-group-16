import { formatChips, localeCatalog } from './locales.mjs';

// Chip targets are sent to Java as decimal strings bounded by Long.MAX_VALUE.
export const MAX_CHIP_DIGITS = 19;
export const FLOP_BOARD_SIZE = 3;
export const TURN_BOARD_SIZE = 4;
export const RIVER_BOARD_SIZE = 5;

export function sameTurn(first, second) {
  return first.engineId === second.engineId
    && first.handId === second.handId && first.revision === second.revision
    && first.actor === second.actor;
}

export function acceptsSnapshot(current, response) {
  return response.engineId === current.engineId && response.sequence >= current.sequence;
}

export function handoffGate() {
  let generation = 0;
  return {
    begin({ engineId, handId, revision, actor }) {
      return { engineId, handId, revision, actor, generation: ++generation };
    },
    conceal() {
      generation++;
    },
    accepts(ticket, snapshot) {
      return ticket.generation === generation && sameTurn(ticket, snapshot);
    },
  };
}

export function publicSnapshot(snapshot) {
  const { cards, hole, validForMillis, ...publicFields } = snapshot;
  return publicFields;
}

export function validTarget(value, min, max) {
  if (!/^\d+$/.test(value)) return false;
  const target = BigInt(value);
  return target >= BigInt(min) && target <= BigInt(max);
}

export { formatChips as chipText };

export function seatLabel(status, streetAction, active, winner) {
  if (winner) return 'winner';
  if (active) return 'acting';
  if (status === 'ACTIVE' || status === 'FOLDED') return streetAction ?? status;
  return status;
}

export function seatedNames(game, lang) {
  const { table, lobby } = localeCatalog.get(lang);
  const localized = game.players.map(player => player.type === 'BOT'
    ? { ...player, name: table.botName(player.seat + 1) } : player);
  const players = localized.map(player => {
    if (!localized.some(other => other.playerId !== player.playerId && other.name === player.name)) return player;
    const seat = lobby.physicalSeat(player.seat + 1);
    return { ...player, name: player.name + ' (' + seat + ')' };
  });
  const action = game.lastAction;
  const lastAction = action && { ...action, name: players.find(p => p.playerId === action.playerId)?.name ?? action.name };
  return { ...game, players, lastAction };
}

export function remainingHumans(players) {
  return players.filter(player => player.type === 'HUMAN' && player.status !== 'DEPARTED');
}

// Native sliders use floating-point numbers. Keep chip amounts exact and limit
// only the number of slider positions; the text field accepts every legal chip.
const MAX_SLIDER_STEPS = 1000n;

function roundedQuotient(numerator, denominator) {
  return (numerator + denominator / 2n) / denominator;
}

export function wagerScale(min, max) {
  const minimum = BigInt(min);
  const span = BigInt(max) - minimum;
  const steps = span < MAX_SLIDER_STEPS ? span : MAX_SLIDER_STEPS;
  return {
    steps: Number(steps),
    targetAt(position) {
      if (steps === 0n) return min;
      const offset = roundedQuotient(BigInt(position) * span, steps);
      return String(minimum + offset);
    },
    positionOf(target) {
      if (span === 0n || !validTarget(target, min, max)) return 0;
      const offset = BigInt(target) - minimum;
      return Number(roundedQuotient(offset * steps, span));
    },
  };
}
