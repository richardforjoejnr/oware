/**
 * Page-object style helpers. Every interactive element in the app carries an accessibility
 * identifier so tests never depend on visible text or screen coordinates:
 *
 *   Home:  home-title, btn-play-ai (primary), btn-continue, btn-journey, btn-learn, btn-level, level-<name>,
 *          btn-more reveals: btn-pass-play, btn-puzzles, btn-heritage, btn-settings
 *   Game:  board, house-A1 … house-A6, house-B1 … house-B6 (value "N seeds"),
 *          store-A, store-B (value "N seeds"), turn-indicator, btn-undo, btn-home, hint
 *   End:   game-over-title, game-over-score, btn-play-again, btn-home-overlay
 */
export const byId = (id: string) =>
  // iOS: "~" = accessibility id selector. Android: the same identifier is the control's resource id
  // (Compose makes it from the testTag, with no package name in front; wdio.conf.ts turns off
  // Appium's adding of one).
  driver.isAndroid ? $(`id=${id}`) : $(`~${id}`);

export async function textOf(id: string): Promise<string> {
  const el = byId(id);
  await el.waitForDisplayed();
  return el.getText();
}

/**
 * Accessibility value, e.g. "4 seeds" for a house. iOS: the element's value. Android: its text.
 * (TalkBack reads a house's seeds from Compose's stateDescription, which UiAutomator2 has no
 * attribute for, so on Android this comes back empty today and game.spec.ts cannot pass there.
 * Adding the seeds as the house's semantic text was tried (2026-11-28) and still read empty; the
 * app needs another way to say them that UiAutomator passes on. Then change the attribute here.)
 */
export async function valueOf(id: string): Promise<string> {
  const el = byId(id);
  await el.waitForDisplayed();
  return (await el.getAttribute(driver.isAndroid ? "text" : "value")) ?? "";
}

export async function seedsIn(house: `${"A" | "B"}${1 | 2 | 3 | 4 | 5 | 6}`): Promise<number> {
  const v = await valueOf(`house-${house}`);
  return parseInt(v, 10);
}

export async function tapHouse(house: `${"A" | "B"}${1 | 2 | 3 | 4 | 5 | 6}`) {
  await byId(`house-${house}`).click();
}

export async function waitForTurn(text: string, timeout = 10_000) {
  await browser.waitUntil(async () => (await textOf("turn-indicator")) === text, {
    timeout,
    timeoutMsg: `expected turn indicator "${text}"`,
  });
}

/**
 * Android only: move the screen's content up by most of a screen, so what is below comes into
 * view. False once there is nothing further down. (On Android a control that is scrolled out of
 * view is not there at all for UiAutomator, where on iOS it exists and is merely not displayed.)
 */
async function scrollDownAndroid(): Promise<boolean> {
  const { width, height } = await browser.getWindowSize();
  return Boolean(
    await browser.execute("mobile: scrollGesture", {
      left: Math.round(width * 0.1),
      top: Math.round(height * 0.2),
      width: Math.round(width * 0.8),
      height: Math.round(height * 0.6),
      direction: "down",
      percent: 0.8,
    }),
  );
}

/** Android only: is the control there, looking further down the screen if it is not in view? */
async function existsBelowAndroid(id: string): Promise<boolean> {
  const el = byId(id);
  while (!(await el.isExisting())) {
    if (!(await scrollDownAndroid())) break;
  }
  return el.isExisting();
}

/** Reveal the secondary menu items on the home screen if they are hidden. */
export async function openMore() {
  if (driver.isAndroid) {
    // The same two steps as below, looking down the screen for Settings (the last row under More).
    if (!(await existsBelowAndroid("btn-settings"))) {
      await byId("btn-more").click();
      await browser.waitUntil(() => existsBelowAndroid("btn-settings"), {
        timeoutMsg: 'element ("btn-settings") still not existing after opening More',
      });
    }
    return;
  }
  const settings = byId("btn-settings");
  if (!(await settings.isExisting())) {
    await byId("btn-more").click();
    // The More rows can run below the fold on a phone (Settings is the last), so wait for it to exist.
    await settings.waitForExist();
  }
}

/** Tap a control that may be below the fold: scroll down to it first. */
export async function tapBelow(id: string) {
  const el = byId(id);
  if (driver.isAndroid) {
    await browser.waitUntil(() => existsBelowAndroid(id), { timeoutMsg: `element ("${id}") still not existing` });
    await el.click();
    return;
  }
  await el.waitForExist();
  for (let i = 0; i < 4 && !(await el.isDisplayed()); i++) {
    await browser.execute("mobile: swipe", { direction: "up" });
  }
  await el.click();
}
