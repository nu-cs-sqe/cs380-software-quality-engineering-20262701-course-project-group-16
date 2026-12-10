# Weekly reports

[Weeks 9–10 and the December 10 integration](weekly-report/report.md) records
the team’s recent work, Kevin’s local feature commit `5d5e3b8` and the
uncommitted merge. The [complete Weeks 5–8 log](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/8284ebeb6428b3f84c577bb6afa1ef72ba28323e/docs/weekly-reports.md)
preserves the original plans, test runs, branch checkpoints, limitations and
follow-ups, including work that was local at the time of each report.

## Week 5 · October 26–November 1

Kevin implemented the deck and verified initial dealing. Invalid draw requests
went from a failing test (`a1490c5`) to validation (`3a53ede`). Estella added
immutable game state (`dfdacf8`) and poker statistics (`f2d2a42`). The team
integrated the shared card model in `881ad79`. The next goal was a playable turn.

## Week 6 · November 2–8

Kevin implemented best-five hand comparison (`8291f17`) and side-pot settlement
with refunds (`1a99b7d`). Estella connected betting and street progression
(`1ac1997`). The played-hand integration used the Swing interface of that week.
Full raises and short all-ins carried into Week 7.

## Week 7 · November 9–15

Kevin added full bets and raises (`fda5bdf`) and individual raise reopening
after short all-ins (`978a826`). Estella persisted lifetime statistics
(`e0d6015`), implemented the legal bot decision policy (`4e421c6`) and
integrated background bots (`ab186e1`). The team tracked departure rules and
combined verification in [issue #20](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/issues/20).

## Week 8 · November 16–22

Kevin implemented funded tables (`12ebd55`), the private pass-and-play desktop
table (`28b45ed`) and packaging with its Java runtime (`01423d6`). Estella
connected SQLite settlement (`3fd2f16`) and bilingual chip recovery
(`6d9ad10`). Six packaged Apple Silicon walkthroughs passed at the November 22
checkpoint. Windows and Linux walkthroughs and reciprocal peer review remained
open. [Week 8 tracker](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/issues/28)
