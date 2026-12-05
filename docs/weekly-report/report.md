# Week 9 (November 23–29, 2026)

**Kevin (K01–K03).** Move lobby readiness and buy-in checks into Java. Allow a
table to start with one ready player. Bots fill the remaining seats.

Java now returns the lineup and validates each buy-in. React displays the
result. A signed-in player who skips Ready keeps their chips.

**GUI testing.** Four local [Playwright tests](../../desktop/e2e/room.test.mjs) passed in the Electron desktop app.

- In both the English and Chinese lobbies, invalid buy-ins showed an error. With two players signed in and one ready, Start seated one human and five bots. The other account kept all 2,000 chips.
- Six players shared one computer, passed it between turns with private cards hidden, and kept the hand result after restarting.
- A solo player chose a seat and viewed their own cards. Play continued after the last human left.

**Other local checks.** 1,763 Java tests and 30 desktop unit tests passed.
Checkstyle and SpotBugs reported zero findings. PIT killed 2,566 of 2,589
mutants in the configured scope. Measuring the desktop controller is tracked under E03.
