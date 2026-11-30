# Phase 7: Experiments and tighter insights

## What to look at
1. **Explore → Tests.** Tap "Start an experiment" and pick a template, or write your own.
   - Templates: no caffeine after 14:00, in bed by 23:00, no screens in the last hour, dinner before 20:00, no
     alcohol, a 10-minute evening walk.
   - Choose the outcome, which direction you hope for, same day or next morning, and 7, 14 or 21 days per block.
2. While it runs, the card shows the baseline/intervention progress. During the intervention it asks "Did you do
   it today?", and **Today** shows the same question so you can answer in one tap.
3. At the end you get the difference with a 95% confidence interval, sample sizes, adherence and a plain verdict:
   clear improvement, clear worsening, no clear change, too few days done, or not enough data.
4. **Relationship detail** now shows the correlation after accounting for the previous day's training load. It
   warns you when load may be the real driver.
5. Insights can never contain praise filler or generic wellness advice. A test enforces the banned list.

## Tested
- 134 unit tests in total. New ones cover:
  - Experiment phases, a clear improvement with its confidence interval, no change, low adherence, still running.
  - t critical values against tables.
  - A partial correlation removing a planted confounder.
  - The text guard: preserved numbers, a changed number, banned words.
- A full experiment lifecycle on fake data.
- Database migrations from v1 to v5.

## Not tested
- The Tests tab and the Today check-in on the phone.
