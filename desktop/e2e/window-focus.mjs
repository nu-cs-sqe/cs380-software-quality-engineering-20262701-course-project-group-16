import { setTimeout as pause } from 'node:timers/promises';

const FOCUS_TIMEOUT_MS = 8_000;
const FOCUS_POLL_MS = 50;
const FOCUS_STABILITY_MS = 250;
const ACTIVATION_INTERVAL_MS = 500;

export async function useNativeWindowFocus(app, page) {
  const session = await page.context().newCDPSession(page);
  // Playwright enables this by default, masking real Electron window blur in the renderer.
  await session.send('Emulation.setFocusEmulationEnabled', { enabled: false });
  const window = await app.browserWindow(page);
  const windowId = await window.evaluate(browserWindow => browserWindow.id);
  return { app, page, windowId };
}

export async function focusWindow(window, phase) {
  await waitForFocus(window, true, phase);
}

async function activateWindow(window) {
  await window.app.evaluate(({ app, BrowserWindow }, windowId) => {
    const target = BrowserWindow.fromId(windowId);
    app.focus({ steal: true });
    target.show();
    target.focus();
  }, window.windowId);
}

export async function blurWindow(window, phase) {
  await window.app.evaluate(({ BrowserWindow }, windowId) => {
    BrowserWindow.fromId(windowId).blur();
  }, window.windowId);
  await waitForFocus(window, false, phase);
}

async function focusState({ app, page, windowId }) {
  const [native, renderer] = await Promise.all([
    app.evaluate(({ BrowserWindow }, id) => {
      const window = BrowserWindow.fromId(id);
      return {
        windowId: id,
        focusedWindowId: BrowserWindow.getFocusedWindow()?.id ?? null,
        isFocused: window.isFocused(),
        isVisible: window.isVisible(),
        isMinimized: window.isMinimized(),
      };
    }, windowId),
    page.evaluate(() => ({
      hasFocus: document.hasFocus(),
      visibilityState: document.visibilityState,
    })),
  ]);
  return { native, renderer };
}

function matchesFocus({ native, renderer }, focused) {
  if (!focused) {
    return !native.isFocused && native.focusedWindowId !== native.windowId && !renderer.hasFocus;
  }
  const isKeyWindow = native.isFocused && native.focusedWindowId === native.windowId;
  const isVisible = native.isVisible && !native.isMinimized
    && renderer.visibilityState === 'visible';
  return isKeyWindow && isVisible && renderer.hasFocus;
}

async function waitForFocus(window, focused, phase) {
  const deadline = performance.now() + FOCUS_TIMEOUT_MS;
  let nextActivation = performance.now();
  let matchingSince;
  let observed;
  do {
    observed = await focusState(window);
    const now = performance.now();
    if (matchesFocus(observed, focused)) {
      matchingSince ??= now;
      if (!focused || now - matchingSince >= FOCUS_STABILITY_MS) return;
    } else {
      matchingSince = undefined;
      if (focused && !observed.native.isFocused && now >= nextActivation) {
        await activateWindow(window);
        nextActivation = now + ACTIVATION_INTERVAL_MS;
      }
    }
    await pause(FOCUS_POLL_MS);
  } while (performance.now() < deadline);
  throw new Error(`Window focus readiness failed during ${phase} (expected focused=${focused})`
    + ` after ${FOCUS_TIMEOUT_MS}ms: ${JSON.stringify(observed)}`);
}
