# Diabetes AI Agent — Development Log

This file is updated every time a meaningful change is made to the project.
It is written for learning — every decision is explained, not just listed.

---

## Session 20 — Automatic Overnight Data from CGM (Removed Manual Night Log)

### Why this matters

The original design required the user to manually fill in a "morning check-in" form every day — wake-up glucose, whether there was a night low or high, etc. This was bad for two reasons:

1. **Human recall is unreliable**: A person waking up at 7 AM cannot accurately remember what their glucose was at 2 AM. The CGM sensor, however, recorded it exactly.
2. **Redundant data entry**: The CGM already stores every reading — the data is in the database. Asking the user to re-enter it manually is extra friction with worse accuracy.

The fix: the app now derives all overnight data automatically from CGM readings stored in the `cgm_readings` table, using the 10:00 PM → 7:30 AM window.

### How the overnight window works

- **Window**: 10:00 PM (22:00) to 7:30 AM next day
- **Wake-up glucose**: The last CGM reading before 7:30 AM — closest to when the person wakes up
- **Night low**: Any reading below 4.0 mmol/L during the window
- **Night high**: Any reading above 9.5 mmol/L during the window

### New file: OvernightCgmService.java

This is the core of the change. It reads CGM data and computes overnight summaries.

Key methods:
- `getLastNightSummary(userId)` — summary for last night (yesterday 10 PM → today 7:30 AM)
- `getSummaryForDate(userId, bedtimeDate)` — summary for a specific night
- `countNightLowsInLastNDays(userId, days)` — how many nights had a low in the last N days
- `countNightHighsInLastNDays(userId, days)` — how many nights had a high
- `averageWakeUpGlucoseLastNDays(userId, days)` — average wake-up glucose
- `countNightsWithDataInLastNDays(userId, days)` — how many nights had any CGM reading

**Performance trick**: `batchSummaries()` fetches ALL overnight readings for N nights in ONE database query, then partitions them in memory by night. This avoids N round-trips for historical queries.

### Files changed

**Services wired to OvernightCgmService:**

| Service | What changed |
|---|---|
| `DashboardService` | Replaced `NightLogService` → now shows `lastNightCgmAvailable`, `lastNightHadLow/High`, `wakeUpGlucose` from CGM |
| `AiContextBuilder` | Replaced `NightLogService` → `=== LAST NIGHT (CGM) ===` section now reads sensor data |
| `HypoRiskService` | Factor 4 (night lows in 7 days) now uses `overnightCgmService.countNightLowsInLastNDays()` |
| `PatternAnalysisService` | All 3 NightLog calls replaced — night lows, highs, avg wake-up glucose from CGM |
| `BedtimePredictionService` | Now uses `getSummaryForDate()` to find the morning glucose after each bedtime log |
| `WeeklyReportService` | Overnight section now uses CGM batch counts instead of NightLog repository |

**Controller changes:**
- Removed: `POST /night-log` (no more manual entry)
- Removed: `GET /daily-status/{userId}` (no longer needed — CGM is always available)
- Added: `GET /overnight-summary/{userId}` — returns the last night's CGM data as a clean DTO

**New DTO:** `OvernightSummaryResponseDto` — fields: `nightDate`, `windowDescription`, `hasCgmData`, `readingCount`, `wakeUpGlucose`, `hadNightLow`, `nightLowValue`, `hadNightHigh`, `nightHighValue`

**DashboardResponseDto changes:**
- Removed: `nightLogDone` (boolean — no longer relevant)
- Added: `lastNightCgmAvailable`, `lastNightHadLow`, `lastNightHadHigh`
- Kept: `wakeUpGlucose` (now sourced from CGM)

### Frontend changes

**Night Log tab** — completely redesigned:
- Old: manual form with wake-up glucose input, night low/high selects, submit button
- New: read-only CGM summary with 4 stat cards (wake-up glucose, night low, night high, reading count)
- Loads automatically when tab is opened

**Dashboard night status bar:**
- Old: showed whether the manual night log form was submitted
- New: shows whether CGM data exists for last night, wake-up glucose, and any low/high flags

### Why we kept the NightLog table

The `NightLog` entity and repository still exist in the database. We didn't delete them because:
1. Historical data already stored there is still valid
2. Removing a DB table during development requires a migration script — more risk than benefit right now
3. `BedtimePredictionService` historically used NightLog to build personal sleep predictions — it now uses CGM instead, but the BedtimeLog entity (recording what the user ate/logged at bedtime) is still used

The NightLog table will become dead weight over time as no new data is written to it.

---

## Session 19 — Weekly Doctor Report

### Why this matters

T1D patients see their endocrinologist every 3 months. In that 15-minute appointment they're expected to explain the last 90 days of glucose management from memory. Most patients can't do that. A weekly report solves two problems: (1) the patient sees trends they can act on between appointments, and (2) the doctor gets structured data instead of anecdotes.

### What was built

**New endpoint:** `GET /report/weekly/{userId}` — returns a full 7-day aggregation.

**New files:** `WeeklyReportResponseDto.java`, `WeeklyReportService.java`

**Modified files:** `InsulinDoseRepository` (added `findByUserIdAndDoseTimeAfter`), `KetoneReadingRepository` (added `findByUserIdAndRecordedAtAfter`), `AppController`, `index.html`, `app.js`, `style.css`

---

### Data aggregated (all 7-day window)

**Glucose (manual + CGM combined):**
- Average glucose, TIR % (3.9–10.0), time below (<3.9), time above (>10.0)
- CV% with stability label (STABLE/VARIABLE/HIGHLY_VARIABLE)
- Lowest and highest readings
- Hypo event count (readings < 3.9), hyper event count (readings > 10.0)
- Fallback: `insufficientGlucoseData: true` if fewer than 3 readings

**Overnight (from NightLog):**
- Morning check-in completion rate (e.g. "6/7 days")
- Night low days, night high days
- Average wake-up glucose

**Insulin:** Total doses, avg rapid-acting u/day, avg long-acting u/day

**Meals:** Total logged, average carbs per meal, most-logged meal type

**Exercise:** Sessions, total minutes, type breakdown (e.g. "2 aerobic, 1 anaerobic")

**Ketones:** Count, highest reading + level label

---

### AI clinical narrative

`WeeklyReportService.generateNarrative()` builds a compact stats block and sends it to Groq (llama-3.3-70b-versatile, temperature 0.3 for factual output, max 200 tokens). The system prompt instructs the model to write exactly 4 sentences covering: glucose control → hypo/hyper patterns → lifestyle → one concern or positive finding.

Temperature 0.3 (vs 0.7 for meal suggestions) keeps the narrative factual and repeatable rather than creative. `maxTokens: 200` is enough for 4 sentences. If Groq fails, the field returns "AI narrative unavailable — check API connectivity" without crashing the report.

---

### Frontend

**New `📋 Report` tab** — appended to the end of the nav.

"Generate This Week's Report" button triggers the API call, shows a loading indicator, then renders the report in-place. The report layout mirrors how endocrinologists read data:
1. Coloured header with patient/period/date
2. Glucose section with a visual TIR bar (red | green | orange segments)
3. 10-cell stats grid: avg, TIR, below, above, CV, readings, lowest, highest, hypo count, hyper count
4. Overnight section
5. 2-column grid for insulin, meals, exercise, ketones
6. AI narrative in a blue box at the bottom

**Print button** appears after the report loads. `window.print()` is called, and the print stylesheet (`@media print`) hides everything except the report tab — the result prints cleanly as a PDF.

**`set(id, text, color)`** helper function writes text into a span by ID and optionally sets its colour — avoids repetitive `getElementById` calls in `renderReport()`.

---

## Session 18 — Exercise Log + Bedtime Hypo Warning

### Why exercise is the hardest T1D problem

T1D patients avoid exercise out of fear. The two physiological effects are opposites:

- **Aerobic exercise** (running, cycling, swimming): muscles burn glucose directly AND increase insulin sensitivity for up to 24h. Glucose drops during the session AND continues dropping overnight via ongoing muscle glycogen replenishment. The peak danger window is 6–12h post-exercise — often 2–3 AM for an evening run.
- **Anaerobic exercise** (weights, sprints, HIIT): cortisol and adrenaline dump glucose into the blood (glucose looks HIGH or normal at bedtime), then muscles spend the next 6–12h silently pulling that glucose back in to replenish glycogen. Patients go to sleep with glucose 9.0 mmol/L and wake up at 3.5.
- **Mixed** (football, martial arts): both effects combined.

The app previously had no exercise log. If a user asked for bedtime advice after a 10km run, the AI had no idea exercise happened — it would treat them like any other night.

---

### What was built

**New entity:** `ExerciseLog` (table: `exercise_logs`)
- Fields: `exerciseType` (AEROBIC/ANAEROBIC/MIXED), `intensityLevel` (LOW/MODERATE/HIGH), `durationMinutes`, `loggedAt`, `notes`
- Follows the same `@ManyToOne User user` pattern as `KetoneReading`

**Two new enums:** `ExerciseType`, `IntensityLevel`

**New service:** `ExerciseLogService` — central place for all exercise logic:
- `log()` / `getLatest()` — CRUD
- `computeRiskContribution(userId)` — returns 0–25 pts for `HypoRiskService`
- `riskFactorDescription(userId)` — human-readable factor string ("high aerobic exercise 3h ago")
- `buildBedtimeAiContext(userId)` — returns a formatted block injected into the AI's bedtime prompt
- `scoreExercise(ExerciseLog)` / `buildDelayedHypoWarning(ExerciseLog)` — private scoring methods

**Two new endpoints:**
- `POST /exercise-log` — log a session
- `GET /exercise-log/latest/{userId}` — fetch latest (204 if none)

---

### Hypo risk scoring: Factor 6

`HypoRiskService` now has 6 factors instead of 5. Exercise is worth up to 25 pts — more than any single other factor — because it is specific evidence of a session, not a general profile.

Scoring table:
| Type | HIGH | MODERATE | LOW |
|---|---|---|---|
| AEROBIC | 25 | 15 | 8 |
| ANAEROBIC | 20 | 12 | 5 |
| MIXED | 22 | 13 | 6 |

Sessions > 60 min add 5 extra pts (more glycogen depleted = deeper crash risk).

Only exercise within the last 24h counts. The points decay to 0 after 24h.

---

### Bedtime AI: exercise context injection

When the user asks for bedtime AI advice, `AiSuggestionService` now calls `exerciseLogService.buildBedtimeAiContext(userId)` and injects it into the `=== BEDTIME DATA ===` section before calling Groq.

Example injected block (aerobic):
```
EXERCISE TODAY: AEROBIC | HIGH intensity | 65 min | 4h ago
CLINICAL NOTE: Aerobic exercise causes continued muscle glycogen depletion and increased
insulin sensitivity for up to 24h post-exercise. Peak delayed hypo risk window is 6–12h
after aerobic exercise — often during sleep for evening sessions. Raise the bedtime
safety threshold by 1–2 mmol/L and recommend a more substantial bedtime snack.
```

The `BEDTIME_PROMPT` was updated from 7 to 8 fields, adding:
```
EXERCISE RISK: <"No exercise today" / "ELEVATED — aerobic exercise 4h ago, delayed hypo window active">
```
This forces the AI to always explicitly address exercise in its response, rendered as a coloured card in the UI.

---

### Delayed hypo warning in the response DTO

`ExerciseLogResponseDto` includes:
- `hypoRiskContribution` — the points added (shown as "+N pts hypo risk" in the UI pill)
- `delayedHypoWarning` — a plain-English clinical warning string, or `null` if the window has passed

Warning windows (how long after exercise the warning persists):
| Type | HIGH | MODERATE | LOW |
|---|---|---|---|
| AEROBIC | 18h | 14h | 8h |
| ANAEROBIC | 14h | 10h | 5h |
| MIXED | 16h | 12h | 6h |

After the window passes, `delayedHypoWarning` is null and the card shows "No significant overnight hypo risk from this session."

---

### UI

**New Exercise tab** — between Meal and Night Log in the nav.

Three info cards at the top explain each exercise type and its glucose effect before the form, so the user knows which type to pick. The form has: type, intensity, duration, optional time (defaults to now), notes.

The result card is colour-coded:
- Red border (`ex-high`) — hypoRiskContribution ≥ 20 pts
- Yellow border (`ex-moderate`) — 10–19 pts
- Green border (`ex-low`) — < 10 pts

`showTab('exercise')` auto-loads the latest exercise session and pre-fills the datetime field.

---

## Session 17 — Bug Fixes: Stats Not Working + Night Log Tab Missing

### Bug 1: Stats returned "insufficient data" for CGM users

**Root cause:** `GlucoseStatsService` only queried the `glucose_readings` table (manual readings). Users who primarily use CGM have very few manual readings (< 7), so the service always returned `insufficientData: true`.

**The data model has two separate glucose sources:**
- `GlucoseReading` — manual finger-prick readings, stored with `LocalDateTime`
- `CgmReading` — synced from Nightscout, stored with `Instant` (UTC) and `glucoseMmol` as a primitive `double`

**Fix:** `GlucoseStatsService.java` now injects `CgmReadingRepository` and fetches both sources before running any math:
```java
List<Double> manual30d = glucoseReadingRepository.findReadingsSince(userId, since30dLocal)
        .stream().map(GlucoseReading::getGlucoseValue).filter(v -> v != null).collect(...);

List<Double> cgm30d = cgmReadingRepository
        .findByUserIdAndRecordedAtAfterOrderByRecordedAtDesc(userId, since30dInstant)
        .stream().map(CgmReading::getGlucoseMmol).collect(...);

List<Double> all30d = new ArrayList<>(manual30d);
all30d.addAll(cgm30d);
```
All TIR, CV%, and estimated HbA1c calculations now run on the combined list. Same pattern for the 90-day window. The `Instant` cutoff is derived with `Instant.now().minus(30, ChronoUnit.DAYS)`.

---

### Bug 2: Dashboard warned about "Night Log tab" — tab was missing from nav

**Root cause:** `tab-night` panel exists in `index.html` HTML but its `<button>` was accidentally never added to the `<nav class="tabs">`. The dashboard warning said "fill in the Night Log tab first" which pointed to an inaccessible tab.

**Fix:**
1. Added `<button class="tab-btn" onclick="showTab('night', this)">🌙 Night Log</button>` to the nav
2. Updated the dashboard warning text to render as a clickable link: clicking "open Night Log tab" now programmatically activates the Night Log tab button

**Key learning:** The tab panel div and its nav button are separate HTML elements. Adding a panel without its nav button leaves it as an orphan — accessible only by direct JS call, not by the user.

---

## Session 16 — 5 Clinical Features: Pre-Bolus Timing, TIR Stats, HbA1c, Alcohol Flag, Ketone Log

### Why these 5 features?

These are the problems T1D patients deal with daily that weren't covered in the app:
1. **Pre-bolus timing** — giving insulin too late causes post-meal spikes; the timing depends on current glucose
2. **Time in Range (TIR)** — replaced HbA1c as the gold standard metric; endocrinologists use it
3. **Estimated HbA1c + CV%** — patients want to know their "score" between doctor visits
4. **Alcohol flag** — alcohol stops the liver releasing glucose overnight, causing delayed hypos
5. **Ketone log** — ketones above 3.0 mmol/L with high glucose = DKA emergency

---

### Feature 1: Pre-bolus timing in AI

**Files changed:** `AiContextBuilder.java`, `AiSuggestionService.java` (PRE_MEAL_PROMPT)

**What it does:** When the user is about to eat, the AI now always outputs a `PRE-BOLUS NOTE` card telling them when to give rapid-acting insulin:
- Glucose < 4.0: eat first, insulin with or after food
- Glucose 4.0–5.5: give insulin right before eating
- Glucose 5.5–8.0: give insulin 10–15 min before
- Glucose > 8.0: give insulin 20–30 min before eating

**How:** `appendMealRequest()` in `AiContextBuilder` was updated to accept `userId`, calls `currentGlucoseService.findLatest(userId)`, computes the timing string, and injects it as `PRE-BOLUS TIMING CONTEXT`. The `PRE_MEAL_PROMPT` was updated to add a `PRE-BOLUS NOTE` to the 8-field output format (was 7 fields). `app.js` ADVICE_META was updated to render the card.

**Key learning:** The AI doesn't automatically know best practices unless told. By injecting the clinical guideline as a context section and mandating the output field, we guarantee the AI always addresses this.

---

### Feature 2 & 3: Time in Range + Estimated HbA1c + CV%

**New files:** `GlucoseStatsResponseDto.java`, `GlucoseStatsService.java`
**Changed files:** `AppController.java` (new `GET /stats/{userId}`), `index.html`, `app.js`, `style.css`

**TIR:** Count glucose readings between 3.9–10.0 mmol/L ÷ total × 100. Target is ≥70%.

**Estimated HbA1c:** Uses the ADAG formula from Diabetes Care 2008:
```
eA1c(%) = (avgGlucose_mmol/L × 1.59) + 2.59
```
This converts the 90-day average glucose to an approximate HbA1c percentage.

**CV% (Coefficient of Variation):**
```
CV = (standard deviation / mean) × 100
```
Target is CV < 36%. A person can have a "good" average but dangerous swings — CV catches this.

**UI:** "My Stats" button on dashboard loads a 3-card grid: TIR bar chart (green/red/orange segments), HbA1c card, and CV% card. Data is fetched on demand, not on every dashboard load.

---

### Feature 4: Alcohol flag on bedtime

**Changed files:** `BedtimeLog.java`, `BedtimeLogRequestDto.java`, `BedtimeLogResponseDto.java`, `BedtimeService.java`, `AiSuggestionService.java`, `index.html`, `app.js`

**What it does:** A checkbox "Had alcohol today" appears in the Bedtime tab. When checked:
1. `hadAlcohol: true` is sent in the `POST /bedtime-log` request and saved to DB
2. When `POST /ai-suggest` is called with BEDTIME context, `AiSuggestionService` reads `hadAlcohol` from the latest BedtimeLog and injects a clinical warning into the bedtime section: `"Alcohol suppresses hepatic gluconeogenesis — elevated risk of delayed hypo 3–8 hours after drinking."`
3. The AI adjusts its SLEEP SAFETY and BEDTIME SNACK advice accordingly

**Why separate persistence?** We want to store this long-term for pattern analysis (e.g., "your night lows occur more often when alcohol was logged").

---

### Feature 5: Ketone log + DKA alert

**New files:** `KetoneReading.java` (entity), `KetoneReadingRepository.java`, `KetoneLogRequestDto.java`, `KetoneLogResponseDto.java`, `KetoneLogService.java`
**Changed files:** `AppController.java` (2 new endpoints), `index.html` (new card in Glucose tab + Glucose tab added to nav), `app.js`, `style.css`

**Ketone interpretation levels:**
- < 0.6 mmol/L: NORMAL
- 0.6–1.5: SLIGHTLY_ELEVATED — monitor
- 1.5–3.0: ELEVATED — contact diabetes team if glucose also high
- > 3.0: DKA_RISK — seek medical attention immediately

**DKA alert on dashboard:** When current glucose > 14 mmol/L, a yellow banner appears: "Glucose is above 14 mmol/L — consider checking blood ketones."

**Glucose tab in nav:** The Glucose tab was hidden from navigation but existed in HTML. Added it back so users can access both glucose logging and ketone logging.

**DB:** Hibernate creates the `ketone_readings` table automatically (ddl-auto=update). The `had_alcohol` column is added to `bedtime_logs` as a nullable Boolean.

---

## Session 15 — Smart AI Suggest: "Already Ate" vs "Before Eating" flow

### The problem we solved

Previously the AI Suggest tab always asked for a meal description, even when the user had already logged that meal. This was redundant — if you logged "Oats and banana" for breakfast, you had to type it again in the AI tab to get post-meal advice.

### What we changed

**New UX flow (2-step):**
1. User picks **MEAL TYPE** (Breakfast / Lunch / Dinner / Snack)
2. Two buttons appear: **"Already Ate"** or **"Before Eating"**

**"Before Eating" path (PRE_MEAL):**
- Shows the meal description input (as before)
- AI gives advice on what to eat, carb/protein targets, food options
- Context sent to AI = `PRE_MEAL`

**"Already Ate" path (POST_MEAL):**
- Calls the new `GET /meals/today/{userId}/{mealType}` endpoint
- If a meal was logged today for that type: shows a green card with the meal name, carbs, protein, and time logged — and **auto-fills the description** field invisibly
- If no meal was logged today: shows a yellow warning and asks to enter it manually
- Context sent to AI = `POST_MEAL`

This eliminates redundant data entry and makes the flow feel natural.

---

### Files changed

**Backend:**

`repository/MealLogRepository.java`
- Added `findTopByUserIdAndMealTypeAndMealTimeAfterOrderByMealTimeDesc(userId, mealType, since)` — a Spring Data JPA derived query that finds the most recent meal of a given type logged after a given timestamp (we pass midnight today as `since`).

`service/MealLogService.java`
- Added `getTodayMeal(userId, mealType)` — calculates `LocalDate.now().atStartOfDay()` as `since`, calls the repo query, and wraps the result in a `MealLogResponseDto` Optional.

`controller/AppController.java`
- Added `GET /meals/today/{userId}/{mealType}` — returns 200 with the meal DTO if found, or 404 (empty body) if not.

**Frontend:**

`static/index.html`
- Replaced the CONTEXT dropdown with a hidden `<input type="hidden" id="ai-context">` that is set programmatically.
- Added the timing choice section: two `.timing-btn` buttons ("Already Ate" / "Before Eating"), hidden until a meal type is selected.
- Added `#ai-retrieved-meal` (green card shown when meal found in DB).
- Added `#ai-no-meal-warn` (yellow warning shown when no meal logged today).
- Wrapped meal description and notes in separate `div` sections (`#ai-desc-section`, `#ai-notes-section`) so they can be shown/hidden independently.
- The "Get AI Advice" button is now hidden by default and only appears after a timing choice is made.

`static/app.js`
- `onMealTypeChange()` — resets all downstream UI when the meal type select changes.
- `chooseMealTiming(choice)` — handles the button click; calls the backend for "already_ate", renders the retrieved meal card or the warning, pre-fills `#ai-desc`.
- `getAiSuggestion()` — now reads `ai-context` from the hidden input (auto-set) instead of a select. Validates that context is set before submitting.
- `api()` — updated to use `res.text()` then `JSON.parse()` instead of `res.json()` directly. This prevents a crash when the backend returns a 404 with no body.

`static/style.css`
- `.timing-choice`, `.timing-label`, `.timing-buttons` — layout for the two-button choice.
- `.timing-btn`, `.timing-btn:hover`, `.timing-btn.active` — styled like cards with a blue active state.
- `.retrieved-meal-card`, `.rm-label`, `.rm-name`, `.rm-meta` — green card for the retrieved meal.
- `.no-meal-warn` — yellow warning card.

---

### Key learning: Spring Data JPA derived queries

The repo method name is very long but it's not arbitrary — Spring parses it:
```
findTop              → LIMIT 1
ByUserId             → WHERE user_id = :userId
AndMealType          → AND meal_type = :mealType
AndMealTimeAfter     → AND meal_time > :since
OrderByMealTimeDesc  → ORDER BY meal_time DESC
```
No SQL needed. Spring generates it at startup.

---

## Session 14 — IOB Tracker, CGM-Based Meal Outcome Resolution, Pattern Analysis Fix

### What we built and WHY

---

### 1. Insulin on Board (IOB) Tracker

**The problem:**
The hypo risk score used a simple time-since-last-dose check (e.g., "rapid insulin 90 min ago → +12 points"). But this ignored *how much* insulin was given. 2 units taken 90 min ago is very different from 12 units taken 90 min ago — the risk is completely different.

**What we built: `IobService`**

Uses a linear decay model:
```
IOB(t) = dose × max(0, (240 - t) / 240)
```
where `t` is minutes elapsed since the dose and 240 is the Duration of Insulin Action (DIA) for rapid-acting insulin.

For example:
- 4 units given 60 min ago → IOB = 4 × (240 - 60) / 240 = 4 × 0.75 = **3.0u still active**
- 4 units given 180 min ago → IOB = 4 × (240 - 180) / 240 = 4 × 0.25 = **1.0u still active**

The service sums contributions from all rapid-acting doses in the last 4 hours. Long-acting insulin (basal) is excluded — it provides flat background coverage, not bolus IOB.

**Why linear decay (not biexponential)?**
The "correct" pharmacokinetic model is biexponential (fast absorption phase then slow decay). However:
- Linear decay is fully transparent — users can verify the math
- For non-medical advisory, the difference in practical outcome is small
- Complex models need individualised parameters (DIA varies from 3-5h per person), which we don't have yet

---

### 2. IOB Wired Into Dashboard, Hypo Risk, and AI Context

**`DashboardResponseDto`** — added `iobUnits` field.

**`DashboardService`** — calls `iobService.calculateTotalIob(userId)`. If IOB > 0, adds `iobUnits` to the response.

**`app.js` dashboard card** — if `iobUnits` is present, shows it in orange below the last insulin dose:
```
"IOB: 2.8u active"
```
This is orange (`#ea580c`) because elevated IOB is a warning signal — not an emergency, but worth noticing before a meal or exercise.

**`HypoRiskService` Factor 3** — replaced time-based scoring with IOB-based scoring:
- Before: "rapid insulin 90 min ago (still active) → +12 pts" — ignores dose size
- After:
  - IOB ≥ 3.0u → +20 pts (significant)
  - IOB ≥ 1.5u → +12 pts (moderate)
  - IOB ≥ 0.5u → +5 pts (small)

This is much more accurate. A large dose taken recently is a genuine risk. A tiny correction dose from 3 hours ago is not.

**`AiContextBuilder`** — added `=== INSULIN ON BOARD (IOB) ===` section before food preferences. If IOB > 0, the AI sees: "Rapid-acting insulin still active: 2.8u (Linear decay over 4-hour duration of action — factor into carb sizing)". This means the AI can say things like "you still have 2.8u active — be careful about going too low on carbs right now."

---

### 3. MealOutcomeService — Auto-Resolve Using CGM

**The problem:**
`MealOutcomeService.recordOutcome()` previously only resolved when the user manually logged a POST_MEAL glucose. With live CGM data, we can resolve outcomes automatically without the user doing anything.

**What we added: `resolveFromCgm(Long userId)`**

Logic:
1. Find all unresolved pre-meal outcomes from the last 4 hours
2. For each, check if the post-meal CGM window (suggestion time + 30 min to suggestion time + 2 hours) has passed (with 15 min grace)
3. If the window has passed, look up CGM readings in that window
4. Take the **peak** (max) CGM reading in the window as the post-meal glucose
5. Classify vs. user's target + 3 mmol/L ceiling (BELOW_TARGET / ON_TARGET / ABOVE_TARGET)

**Why peak, not average?**
Post-meal spikes are what matter clinically. The peak tells you whether the meal caused a problematic spike. The average would smooth it out and miss a sharp spike that returned to normal.

**`NightscoutSyncService`** — now calls `mealOutcomeService.resolveFromCgm(userId)` after saving new CGM readings (only when `saved > 0`). This means every time new CGM data arrives, pending meal outcomes are automatically resolved. The user no longer needs to manually log a "POST_MEAL glucose" — the CGM does it for them.

---

### 4. PatternAnalysisService — Import Fix

**Bug:** `ChronoUnit` (used for `Instant.minus(7, ChronoUnit.DAYS)`) was not found because `java.time.*` is a wildcard for the `java.time` package only, not sub-packages. `ChronoUnit` lives in `java.time.temporal.ChronoUnit`.

**Fix:** Added explicit `import java.time.temporal.ChronoUnit;`

---

### Summary of Files Changed This Session

| File | Change |
|------|--------|
| `service/IobService.java` | **Created** — linear IOB decay model for rapid-acting insulin |
| `repository/InsulinDoseRepository.java` | Added `List` import (was missing) |
| `dto/DashboardResponseDto.java` | Added `iobUnits` field |
| `service/DashboardService.java` | Injected `IobService`, populate `iobUnits` on dashboard |
| `service/HypoRiskService.java` | Factor 3 replaced: time-based → IOB-based scoring |
| `ai/AiContextBuilder.java` | Injected `IobService`, added IOB section to AI context |
| `service/MealOutcomeService.java` | Added `resolveFromCgm()` — auto-resolves outcomes from CGM peak |
| `service/NightscoutSyncService.java` | Calls `resolveFromCgm()` after each sync that saves new readings |
| `service/PatternAnalysisService.java` | Fixed missing `ChronoUnit` import |
| `static/app.js` | Dashboard insulin card shows orange "IOB: Xu active" when IOB > 0 |

---

## Session 13 — Learning Agent Core: Meal Memory, Conversation History, Hypo Prediction

### What we built and WHY

---

### 1. Meal Memory + Outcome Tracking (MealOutcome)

**The problem:**
The AI made carb suggestions but had no way of knowing if they worked. It couldn't say "last time you had rice and dal with a 45g target, your glucose went to 10.2 — let's try 40g today." Without feedback, the suggestions didn't improve over time.

**What we built:**
- **`MealOutcome` entity** — stores each PRE_MEAL AI suggestion and its eventual post-meal glucose result
- **`MealOutcomeRepository`** — queries for pending (unresolved) outcomes and past resolved outcomes
- **`MealOutcomeService`** — three methods:
  1. `recordSuggestion()` — called after every PRE_MEAL AI response. Parses the carb target using regex (`CARB TARGET: 45g`) and saves it.
  2. `recordOutcome()` — called automatically when a POST_MEAL glucose reading is logged. Finds the most recent unresolved suggestion within 4 hours and links the glucose to it. Classifies as BELOW_TARGET / ON_TARGET / ABOVE_TARGET vs user's personal target + 3 mmol/L ceiling.
  3. `buildContextSection()` — returns a formatted history block for the AI context. Shows same-meal-type outcomes first (most relevant), then other recent outcomes.

**Why "target + 3 mmol/L"?**
Post-meal glucose is naturally higher than fasting target. The ADA guideline is <10 mmol/L at 2 hours. Using `target + 3` is a reasonable personal ceiling — if someone's target is 6, a post-meal of 9 is acceptable (ON_TARGET), but 10+ is ABOVE_TARGET.

**How it flows:**
```
POST /ai-suggest PRE_MEAL → AI responds → MealOutcomeService.recordSuggestion() → saves record (unresolved)
POST /glucose-readings with tag=POST_MEAL → GlucoseReadingService.create() → MealOutcomeService.recordOutcome() → resolves record
Next POST /ai-suggest → AiContextBuilder.appendMealOutcomeHistory() → AI sees history
```

**Carb parsing:**
```java
Pattern.compile("CARB TARGET:\\s*(\\d+(?:\\.\\d+)?)g", Pattern.CASE_INSENSITIVE)
```
This regex handles "CARB TARGET: 45g", "CARB TARGET: 45.5g", any case. Returns null if not found (e.g., for BEDTIME context).

---

### 2. AI Conversation Memory — ConversationHistory

**The problem:**
Every AI call started fresh. If you asked for pre-meal advice for lunch, got 45g, then asked for post-meal analysis 2 hours later, the AI had no memory of what it said. Each call was stateless.

**What we built:**
- **`ConversationHistory` entity** — stores pairs of user summary + AI response
- **`ConversationHistoryRepository`** — `findLast4ByUserId()` returns the last 4 records (= 2 full exchanges), ordered newest-first. `pruneOldest()` is a native SQL query that deletes records beyond cap 20 — keeps the table lean without a scheduled job.
- **`ConversationHistoryService`** — two methods:
  1. `saveExchange()` — saves a compact user summary + full AI response as a pair. User side is a 1-line summary (not the full 500-token context). AI side is the full response (already compact at max 220 words).
  2. `buildContextSection()` — formats the last 4 records (2 exchanges) into a `=== TODAY'S CONVERSATION HISTORY ===` section. Reverses the order so it reads chronologically.

**Why not store the full context as history?**
The user-side context is 500+ tokens of structured data. Injecting the last 2 full contexts would roughly double token usage per call. Instead, we store: `"PRE_MEAL | LUNCH | rice and dal | notes: going for a walk after"`. The AI understands what was discussed without the full data dump.

**Where it's injected:**
Right before the meal request section in the context — the last thing the AI reads before generating advice. This positioning means it's most fresh in the model's context window.

**Java 17 note:**
`List.reversed()` was added in Java 21. On Java 17, use `Collections.reverse(new ArrayList<>(list))`.

---

### 3. Hypo Prediction — Linear Extrapolation

**The problem:**
The hypo risk score (0-100) tells you the current risk level but not WHEN a hypo might happen. A user at 6.0 mmol/L and falling at 0.1 mmol/L per minute will hit 4.0 in 20 minutes — that's urgent. A user at 6.0 mmol/L and stable is fine.

**What we built:**
`HypoRiskService.predictHypo()` — uses least-squares linear regression over the last 5 readings to compute:
1. The rate of change (mmol/L per minute)
2. The current glucose level (from the regression line at x=0)
3. Time to 4.0 mmol/L at the current rate

Returns a prediction string if:
- Glucose is falling (negative slope)
- The predicted time to 4.0 is within 2 hours
- Adds "URGENT — " prefix if < 30 minutes

**Why least-squares, not simple first-to-last slope?**
A simple slope uses only 2 of the 5 data points. One noisy reading at either end would wildly distort the result. Least squares fits the best straight line through all 5 points simultaneously — much more robust to individual reading variability.

**The regression math:**
```
x = minutes ago (0 = now, positive = in the past)
y = glucose at that time
slope = (n*Σxy - Σx*Σy) / (n*Σx² - (Σx)²)
intercept = (Σy - slope*Σx) / n  → this is glucose at x=0 (now)
rateForward = -slope  (going forward in time = decreasing x)
minutesToHypo = (currentGlucose - 4.0) / |rateForward|
```

**Where it appears:**
- `HypoRiskResult.hypoPrediction` (service layer)
- `AiSuggestResponseDto.hypoPrediction` (API response — shows in the dashboard JSON)
- `AiContextBuilder.appendHypoRisk()` — injected as `TREND PREDICTION:` line so the AI factors it in
- `index.html` + `app.js` — shows as a colored warning banner above the AI advice (orange = warning, red = urgent)

---

### Summary of Files Added / Changed

**New files:**
| File | Purpose |
|------|---------|
| `entity/MealOutcome.java` | Stores AI carb suggestions + post-meal glucose outcomes |
| `entity/ConversationHistory.java` | Stores last N AI exchanges per user |
| `repository/MealOutcomeRepository.java` | Queries for pending/resolved outcomes |
| `repository/ConversationHistoryRepository.java` | Queries history + prunes old records |
| `service/MealOutcomeService.java` | Record suggestion, record outcome, build context section |
| `service/ConversationHistoryService.java` | Save exchange, build context section |

**Modified files:**
| File | Change |
|------|--------|
| `dto/HypoRiskResult.java` | Added `hypoPrediction` field |
| `dto/AiSuggestResponseDto.java` | Added `hypoPrediction` field (returned to frontend) |
| `service/HypoRiskService.java` | Added `predictHypo()` least-squares regression method |
| `service/AiSuggestionService.java` | Wire in MealOutcomeService + ConversationHistoryService |
| `service/GlucoseReadingService.java` | Call `recordOutcome()` when POST_MEAL reading is saved |
| `ai/AiContextBuilder.java` | Inject MealOutcomeService, ConversationHistoryService; add new context sections |
| `static/app.js` | Show `hypoPrediction` as colored banner in AI tab |
| `static/index.html` | Added `#hypo-prediction` div in AI tab |

---

## Session 12 — Hardening: Type Safety, Exception Architecture, and Data Integrity

### What we fixed and WHY

---

### 1. Glucose Values: Integer → Double (across the entire system)

**The problem:**
All glucose readings were stored as `Integer`. Real glucometers give values like 4.2, 7.8, 11.5. Storing as Integer meant every decimal was silently truncated — a reading of 3.8 (borderline low) became 3 (critically low). This corrupted:
- The status classification (LOW/NORMAL/HIGH)
- The hypo risk score (was doing comparisons like `glucose <= 3` on wrong values)
- Pattern averages, trend calculations, bedtime predictions
- Everything the AI sees in its context

**What we changed:**
- `GlucoseReading.glucoseValue`: `Integer` → `Double` (entity + both DTOs)
- `BedtimeLog.bedtimeGlucose`: `Integer` → `Double` (entity + both DTOs)
- `NightLog.wakeUpGlucose`, `nightLowValue`, `nightHighValue`: `Integer` → `Double` (entity + both DTOs)
- `HypoRiskResult.currentGlucose`: `Integer` → `Double`
- All `mapToInt(GlucoseReading::getGlucoseValue)` calls across services: → `mapToDouble(...)`
- All comparison thresholds (e.g. `glucose < 4`) unchanged in logic, but now work on real decimal values

**Why Double and not BigDecimal?**
BigDecimal is for financial precision (avoiding rounding of 0.1 + 0.2 type errors). Glucometers report to 1 decimal place. Double is precise enough for mmol/L values in the range 1.5–33.3 and avoids the verbosity of BigDecimal arithmetic across the codebase.

**Database impact:**
PostgreSQL will widen the `INTEGER` columns to `FLOAT8` (double precision) on next startup because `ddl-auto=update`. This is a non-destructive migration — existing integer data is preserved, just widened.

---

### 2. Realistic Validation Bounds on Glucose Inputs

**The problem:**
`@Positive` on `glucoseValue` only blocked 0 and negatives. It allowed values like 1, 500, or 9999 — all physiologically impossible. The WHO glucometer range is 1.1–33.3 mmol/L.

**What we changed:**
- `GlucoseReadingRequestDto`: `@Positive Integer` → `@DecimalMin("1.5") @DecimalMax("33.3") Double`
- `BedtimeLogRequestDto`: same bounds
- `NightLogRequestDto`: `wakeUpGlucose` gets same bounds; `nightLowValue` gets min 1.0 (can be critically low); `nightHighValue` gets same max

**How it works:**
`@DecimalMin` and `@DecimalMax` from Jakarta Validation work on Double. If someone sends `"glucoseValue": 500`, the request is rejected at the controller layer with a `400 Bad Request` before any service logic runs.

---

### 3. Custom AppException — Separating Intentional 400s from Unexpected 500s

**The problem:**
`GlobalExceptionHandler` had:
```java
@ExceptionHandler(RuntimeException.class)
public ResponseEntity<ErrorResponseDto> handleRuntime(RuntimeException ex) {
    return build(HttpStatus.BAD_REQUEST, ex.getMessage());
}
```
This caught **every** RuntimeException — including `NullPointerException`, `ClassCastException`, etc. — and returned `400 Bad Request`. That's wrong: a genuine bug in the code returned 400 ("your request was bad") instead of 500 ("we broke"). This masked bugs during development and would confuse API consumers.

**What we changed:**
1. Created `AppException extends RuntimeException` — a deliberate signal that the *user* did something wrong ("User not found", "Night log already submitted", etc.)
2. All services now throw `new AppException(message)` instead of `new RuntimeException(message)`
3. `GlobalExceptionHandler` now has `@ExceptionHandler(AppException.class)` → 400
4. Unexpected `RuntimeException` (NPE, etc.) falls through to the existing `@ExceptionHandler(Exception.class)` catch-all → 500

**The result:**
- `AppException("User not found")` → 400 Bad Request ✅
- `NullPointerException` from a bug → 500 Internal Server Error ✅
- Client gets meaningful signal; developer gets honest error codes in logs

**Why extend RuntimeException?**
`RuntimeException` is "unchecked" — you don't need to declare it with `throws`. This keeps service method signatures clean. Checked exceptions (e.g. `Exception`) would force every caller to add `throws` or try/catch.

---

### 4. @Transactional on All Write Methods

**The problem:**
All service write methods (create, logNight, upsert, etc.) were calling `repository.save()` without `@Transactional`. For most methods that do one save, this is fine. But consider `NightLogService.logNight()`:

```java
// Check if today's log exists (READ)
if (nightLogRepository.findByUserIdAndLogDate(...).isPresent()) {
    throw new AppException(...);
}
// Save new log (WRITE)
nightLogRepository.save(log);
```

Without `@Transactional`, these are two separate database transactions. In theory, two simultaneous requests from the same user could both pass the check and both save — creating a duplicate. The DB unique constraint would catch the second one, but you'd get a DataIntegrityViolationException instead of a clean AppException. More importantly, if a service is ever extended to do two saves, the second one failing would leave partial data without rollback.

**What we changed:**
Added `@Transactional` to create/upsert/logNight in:
- `UserService`
- `GlucoseReadingService`
- `InsulinDoseService`
- `MealLogService`
- `NightLogService`
- `FoodPreferenceService`
- `BedtimeService`

**What @Transactional does:**
Spring wraps the method in a database transaction. If any exception is thrown before the method returns, all DB writes inside are rolled back. If the method returns normally, all writes are committed atomically.

---

### 5. Removed Legacy /suggestions Endpoint

**The problem:**
`SuggestionService` had a formula bug:
```java
double suggestedCarbs = latestInsulin.getUnits() * carbRatio;
```
This calculates "how many carbs did this insulin dose cover" — which is the *inverse* of a suggestion. If you took 4 units and your ratio is 1:15, it tells you 60g — but that's the carbs the insulin was meant to cover, not a fresh suggestion for what to eat.

A real carb suggestion depends on current glucose, target glucose, trends, and meal context — which is exactly what `/ai-suggest` (PRE_MEAL context) already does correctly.

**What we removed:**
- `POST /suggestions` endpoint from `AppController`
- `SuggestionService.java` (deleted)
- `SuggestRequestDto.java` (deleted)
- `SuggestResponseDto.java` (deleted)
- The `Suggest` entity is kept (Hibernate won't touch the `suggestions` table on startup — no data loss)

---

### 6. Hypo Risk Score Disclaimer in AI Context

**The problem:**
The AI saw "Score: 42/100 (MODERATE)" with no context about what that means. It might over-weight this number as a clinical measurement.

**What we added:**
A one-line note in `AiContextBuilder.appendHypoRisk()`:
```
NOTE: This is a relative safety indicator derived from available data — NOT a clinical diagnostic tool.
```
This primes the AI to use the score as one signal among many, not as ground truth.

---

### 7. Post-Meal Spike Data Gap Warning in AI Context

**The problem:**
`PatternAnalysisService.findHighestRiskMealType()` detects spikes by looking for HIGH glucose readings 30–120 min after each logged meal. If a user never logs glucose after eating, the spike rate for every meal type is 0% — and the AI gets told "no spike risk detected" when the real answer is "no data to tell".

**What we added:**
A `DATA NOTE` in the AI context for POST_MEAL calls:
```
DATA NOTE: Post-meal spike patterns above only reflect meals where the user manually logged
glucose 30-120 min after eating. Meals with no post-meal reading are excluded — spike risk
may be underestimated.
```
The AI can now factor in the possibility that pattern data is incomplete when giving post-meal advice.

---

### Summary of Files Changed

| File | Change |
|------|--------|
| `entity/GlucoseReading.java` | `Integer glucoseValue` → `Double` |
| `entity/NightLog.java` | `Integer wakeUpGlucose/nightLowValue/nightHighValue` → `Double` |
| `entity/BedtimeLog.java` | `Integer bedtimeGlucose` → `Double` |
| `dto/GlucoseReadingRequestDto.java` | `@Positive Integer` → `@DecimalMin/@DecimalMax Double` |
| `dto/GlucoseReadingResponseDto.java` | `Integer` → `Double` |
| `dto/NightLogRequestDto.java` | `Integer` → `Double` + bounds |
| `dto/NightLogResponseDto.java` | `Integer` → `Double` |
| `dto/BedtimeLogRequestDto.java` | `Integer` → `Double` + bounds |
| `dto/BedtimeLogResponseDto.java` | `Integer` → `Double` |
| `dto/HypoRiskResult.java` | `Integer currentGlucose` → `Double` |
| `config/AppException.java` | **NEW** — custom exception for deliberate 400s |
| `config/GlobalExceptionHandler.java` | `RuntimeException` → `AppException` handler |
| `service/GlucoseReadingService.java` | `int` → `double`, `@Transactional`, `AppException` |
| `service/HypoRiskService.java` | `Integer/int` → `Double/double`, `mapToDouble`, `AppException` |
| `service/PatternAnalysisService.java` | `mapToInt` → `mapToDouble` (all occurrences) |
| `service/BedtimePredictionService.java` | `int` → `double` everywhere, `mapToDouble` |
| `service/AiSuggestionService.java` | `int bedtimeBg` → `double`, `AppException` |
| `service/UserService.java` | `@Transactional`, `AppException` |
| `service/InsulinDoseService.java` | `@Transactional`, `AppException` |
| `service/MealLogService.java` | `@Transactional`, `AppException` |
| `service/NightLogService.java` | `@Transactional`, `AppException` |
| `service/FoodPreferenceService.java` | `@Transactional`, `AppException` |
| `service/BedtimeService.java` | `@Transactional`, `AppException` |
| `service/SuggestionService.java` | **DELETED** — wrong formula, replaced by /ai-suggest |
| `dto/SuggestRequestDto.java` | **DELETED** |
| `dto/SuggestResponseDto.java` | **DELETED** |
| `controller/AppController.java` | Removed `/suggestions` endpoint + `SuggestionService` injection |
| `ai/AiContextBuilder.java` | `mapToDouble`, hypo risk disclaimer, post-meal data gap note |

---

## Session 1 — Fixing Bugs + Expanding the User Model

### What we changed and WHY

---

### 1. Fixed `Main.java` — The App Wouldn't Even Start

**Before:**
```java
public class Main {
    public static void main(String[] args) {
        System.out.printf("Hello and welcome!");
    }
}
```

**After:**
```java
@SpringBootApplication
public class Main {
    public static void main(String[] args) {
        SpringApplication.run(Main.class, args);
    }
}
```

**Why this matters:**
`@SpringBootApplication` is the trigger that tells Spring Boot to:
- Scan all classes in this package for annotations like `@RestController`, `@Service`, `@Repository`
- Auto-configure the database connection, web server (Tomcat), and everything else
- `SpringApplication.run()` actually boots the embedded Tomcat server on port 8081

Without it, the app is just a plain Java program that prints "Hello" and exits.

---

### 2. Fixed `Suggest.java` — Missing `@Id` (JPA Would Crash)

**Before:**
```java
@Entity
public class Suggest {
    private double estimatedCarbs;
    ...
}
```

**After:**
```java
@Entity
@Table(name = "suggestions")
public class Suggest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private double estimatedCarbs;
    ...
}
```

**Why this matters:**
Every JPA `@Entity` MUST have a field marked with `@Id`. JPA uses this to uniquely identify rows in the database.
`@GeneratedValue(strategy = GenerationType.IDENTITY)` tells the database to auto-increment the ID (1, 2, 3...).
Without `@Id`, Hibernate throws `AnnotationException` on startup and the app crashes immediately.

---

### 3. Fixed Repository Method Names — Spring Data JPA Magic

**Before (broken):**
```java
Optional<GlucoseReading> findTopUserIdOrderByReadingTimeDesc(Long userId);
```

**After (correct):**
```java
Optional<GlucoseReading> findTopByUserIdOrderByReadingTimeDesc(Long userId);
```

**Why this matters — how Spring Data JPA works:**
Spring Data JPA reads your method name and generates the SQL query automatically. The method name is parsed like a sentence:
- `findTop` → SELECT ... LIMIT 1
- `By` → WHERE (this keyword is mandatory before filters)
- `UserId` → WHERE user_id = ?
- `OrderBy` → ORDER BY
- `ReadingTimeDesc` → reading_time DESC

Without the `By` keyword, Spring cannot parse the method name and throws an exception at startup.
This "method name as query" pattern is called **Derived Query Methods** — one of Spring Data JPA's most useful features.

We also added a custom JPQL query for the 2-hour glucose window:
```java
@Query("SELECT g FROM GlucoseReading g WHERE g.user.id = :userId AND g.readingTime >= :since ORDER BY g.readingTime DESC")
List<GlucoseReading> findReadingsSince(@Param("userId") Long userId, @Param("since") LocalDateTime since);
```

When the method name gets complex, use `@Query` with JPQL (Java Persistence Query Language — like SQL but uses class/field names instead of table/column names).

---

### 4. Fixed `/suggestions` Endpoint — `@RequestParam` vs `@RequestBody`

**Before (broken):**
```java
@PostMapping("/suggestions")
public ResponseEntity<SuggestResponseDto> suggestion(@Valid @RequestParam SuggestRequestDto request) {
```

**After:**
```java
@PostMapping("/suggestions")
public ResponseEntity<SuggestResponseDto> suggestion(@Valid @RequestBody SuggestRequestDto request) {
```

**Why this matters:**
- `@RequestParam` reads from the URL query string: `POST /suggestions?userId=1`
  - Only works for simple types (String, int) — NOT for objects/DTOs
- `@RequestBody` reads from the HTTP request body (JSON):
  ```json
  { "userId": 1 }
  ```
  - This is the correct way to pass complex objects in a REST API POST request

Using `@RequestParam` with a DTO object causes Spring to throw a `MethodArgumentTypeMismatchException`.

---

### 5. Removed `suggestInsulin()` from `SuggestionService`

**Why:**
This method calculated and returned an insulin dose recommendation. In many countries suggesting specific insulin doses without a medical licence is illegal. This app acts as a **nutritionist and fitness coach only** — it can suggest carbs, protein, meal timing, and workout nutrition, but never insulin amounts. Removed permanently.

---

### 6. Added `weightKg` and `activityLevel` to `User`

**New fields:**
```java
@Positive
private Double weightKg;

@Enumerated(EnumType.STRING)
private ActivityLevel activityLevel;
```

**New enum `ActivityLevel`:**
```java
SEDENTARY, LIGHTLY_ACTIVE, MODERATELY_ACTIVE, VERY_ACTIVE, ATHLETE
```

**Why `@Enumerated(EnumType.STRING)`:**
Without this, JPA stores the enum as an integer (0, 1, 2...). If you ever add a value in the middle of the enum, all stored values shift meaning — a data corruption bug. Using `EnumType.STRING` stores the name ("SEDENTARY") so it's always readable and safe to change.

**Why we need weight and activity level:**
These two fields are the foundation of sports nutrition math:
- **Protein target** = 1.6–2.2g per kg of bodyweight (higher for athletes)
- **Carb target** = varies by activity: sedentary ~3g/kg, athlete ~7g/kg
- For a Type 1 diabetic specifically, knowing activity level helps predict when glucose may drop (exercise increases insulin sensitivity significantly)

---

### 7. Created `UserService` + User DTOs + User Endpoints

**What's a DTO (Data Transfer Object)?**
A DTO is a simple class that carries data between layers. We use two per entity:
- `UserRequestDto` — what the client SENDS to create a user (includes validation)
- `UserResponseDto` — what the server SENDS BACK (can omit sensitive fields)

We never expose the `@Entity` directly in the API because:
1. Entities have JPA metadata that shouldn't be in HTTP responses
2. You might want to hide some fields (e.g. password)
3. Request shape and response shape are often different

**New endpoints:**
```
POST /users        → create a new user profile
GET  /users/{id}   → retrieve a user by ID
```

**Pattern used — Builder:**
```java
User user = User.builder()
    .name(request.getName())
    .weightKg(request.getWeightKg())
    ...
    .build();
```
Lombok's `@Builder` generates this builder pattern so you don't need a constructor with 8 parameters in a specific order. Much more readable, less error-prone.

---

## What's Next

- [x] Integrate Claude AI API as the AI agent brain
- [x] Build `AiContextBuilder` — gather all relevant user data into a structured prompt
- [x] Add `/ai-suggest` endpoint — the main AI consultation endpoint
- [ ] Add `PatternAnalysisService` — mine historical glucose data to find personal trends (night lows, post-meal spikes)
- [ ] Add proper global error handling (`@ControllerAdvice`)

---

## Session 2 — Building the AI Agent Layer

### What we built and WHY

---

### 1. The Big Picture — What is an AI Agent?

Before the code, the concept.

A plain chatbot just responds to what you type. An **agent** is different — it has:
1. **A role** — defined by a system prompt (e.g. "You are a nutritionist for T1D")
2. **Context** — real data fed in with every call (glucose levels, insulin history, profile)
3. **Rules** — things it must and must never do, enforced in the system prompt
4. **Personalisation** — responses change based on who the user is and what their data shows

In this project, every call to `/ai-suggest` goes through this pipeline:

```
HTTP Request
    ↓
AiSuggestRequestDto (what the user sends)
    ↓
UserRepository → fetch full user profile
    ↓
AiContextBuilder → pull glucose + insulin history from DB, format as text
    ↓
AiSuggestionService → send system prompt + context to Claude Haiku
    ↓
AnthropicApiResponse → parse the JSON response
    ↓
AiSuggestResponseDto → return advice + token counts to client
```

Each step has one job. This is the agent pattern.

---

### 2. `AnthropicConfig.java` — Dependency Injection for HTTP Clients

```java
@Configuration
public class AnthropicConfig {

    @Value("${anthropic.api.key}")
    private String apiKey;

    @Bean
    public RestClient anthropicRestClient() {
        return RestClient.builder()
                .baseUrl("https://api.anthropic.com")
                .defaultHeader("x-api-key", apiKey)
                .defaultHeader("anthropic-version", "2023-06-01")
                .build();
    }
}
```

**Why `@Configuration` + `@Bean`:**
`@Configuration` marks a class as a source of Spring beans. `@Bean` on a method tells Spring "call this method once, store the result, and inject it wherever it's needed." This means:
- Only one `RestClient` is created for the whole app (singleton)
- The API key is loaded from `application.properties` — not hardcoded
- Any service that needs to call Anthropic just declares `private final RestClient anthropicRestClient` — Spring injects it automatically

**Why `RestClient` (not `RestTemplate` or `WebClient`):**
- `RestTemplate` is the old way — still works but being phased out
- `WebClient` is for async/reactive programming — overkill here
- `RestClient` (Spring Boot 3.2+) is the new, clean, synchronous HTTP client — exactly right for this use case

**`@Value("${anthropic.api.key}")`:**
Reads the `anthropic.api.key` property from `application.properties`. You can also set it as an environment variable `ANTHROPIC_API_KEY` — the `${ANTHROPIC_API_KEY:your-api-key-here}` syntax means "use the env var if set, otherwise fall back to the literal default."

---

### 3. Anthropic API DTOs — Mapping the JSON Contract

The Anthropic API expects this JSON structure for a request:
```json
{
  "model": "claude-haiku-4-5-20251001",
  "max_tokens": 500,
  "system": "You are a nutritionist...",
  "messages": [
    { "role": "user", "content": "Here is my glucose data..." }
  ]
}
```

And it returns:
```json
{
  "content": [{ "type": "text", "text": "CARB SUGGESTION: 45g — ..." }],
  "usage": { "input_tokens": 412, "output_tokens": 87 }
}
```

We created four small classes to represent these structures:
- `AnthropicMessage` — `{ role, content }`
- `AnthropicApiRequest` — the full outgoing request
- `AnthropicContent` — one block in the response content array
- `AnthropicUsage` — token counts
- `AnthropicApiResponse` — the full incoming response

**`@JsonProperty("input_tokens")`:**
Anthropic's JSON uses `snake_case` (e.g. `input_tokens`, `max_tokens`). Java uses `camelCase` (e.g. `inputTokens`, `maxTokens`). `@JsonProperty` maps the JSON key name to the Java field name so Jackson (Spring's JSON library) can deserialise it correctly.

---

### 4. `AiContextBuilder.java` — The Data Pipeline

This is the most important non-obvious piece of the agent. The AI only knows what you tell it. If you give it vague information, you get vague advice. If you give it precise, structured data, you get precise, personalised advice.

`AiContextBuilder` pulls data from three repositories and formats it as structured text:

```
=== USER PROFILE ===
Name: Yash
Weight: 72.0 kg
Activity Level: MODERATELY_ACTIVE
Insulin-to-Carb Ratio: 1 unit covers 15g carbs
Target Glucose: 6 mmol/L

=== GLUCOSE DATA ===
Latest reading: 8 mmol/L (HIGH) at 13:15 29-Apr
Context tag: PRE_MEAL
2-hour high: 9 mmol/L
2-hour low:  7 mmol/L
Readings in last 2h: 3

=== LAST INSULIN DOSE ===
Type: RAPID_ACTING
Units: 4.0
Time: 12:45 29-Apr

=== MEAL BEING PLANNED ===
Meal type: LUNCH
Food: rice and chicken curry
Extra notes: going for a 30-min walk after

Please give me your carb suggestion...
```

This entire block becomes the "user message" that goes to the AI. The AI's system prompt defines its role; this context block gives it the data to work with. Together they make the response personalised.

**Key method — 2-hour glucose window:**
```java
LocalDateTime twoHoursAgo = LocalDateTime.now().minusHours(2);
List<GlucoseReading> recent = glucoseReadingRepository.findReadingsSince(userId, twoHoursAgo);
int high = recent.stream().mapToInt(GlucoseReading::getGlucoseValue).max().orElse(0);
int low  = recent.stream().mapToInt(GlucoseReading::getGlucoseValue).min().orElse(0);
```
`Stream.mapToInt().max()` returns an `OptionalInt` — `.orElse(0)` handles the case where there are no readings.

---

### 5. The System Prompt — The AI's Job Description

```java
private static final String SYSTEM_PROMPT = """
    You are a certified nutritionist and fitness trainer specialising in Type 1 Diabetes.
    
    STRICT RULES:
    1. NEVER suggest insulin doses or adjustments.
    2. NEVER diagnose or prescribe.
    3. Keep responses under 200 words.
    
    FORMAT your response exactly like this:
    CARB SUGGESTION: <amount>g — <reason>
    PROTEIN SUGGESTION: <amount>g — <reason>
    NUTRITION TIP: <one tip>
    PATTERN ALERT: <observation or "None noted">
    """;
```

**Why this structure matters:**
- **Role definition** — tells the AI what persona to adopt
- **Strict rules** — hard boundaries the AI should never cross (no insulin advice)
- **Word limit** — keeps responses short = fewer output tokens = lower cost
- **Forced format** — structured output makes the response easier to parse or display in a UI later

The `"""..."""` syntax is a Java **Text Block** (introduced in Java 15). It lets you write multi-line strings without `\n` and string concatenation. Much more readable for prompts.

---

### 6. How the API Call Works in `AiSuggestionService`

```java
AnthropicApiResponse apiResponse = anthropicRestClient
        .post()
        .uri("/v1/messages")
        .body(apiRequest)        // Java object → JSON automatically
        .retrieve()
        .body(AnthropicApiResponse.class);  // JSON → Java object automatically
```

This is all you need. Spring's `RestClient`:
1. Serialises `apiRequest` to JSON using Jackson
2. Sends a POST to `https://api.anthropic.com/v1/messages` with all the pre-configured headers
3. Deserialises the response JSON back into `AnthropicApiResponse`

**Token usage in the response:**
We include `inputTokensUsed` and `outputTokensUsed` in our response DTO. This isn't just for show — while learning you can see exactly how many tokens each call costs, which helps you optimise your prompts.

At Haiku pricing: a 400 input + 100 output token call = ~$0.0006 (less than a tenth of a cent).

---

### How to Test This Endpoint

**Step 1 — Create a user:**
```
POST /users
{
  "name": "Yash",
  "email": "yash@example.com",
  "insulinToCarbRatio": 15,
  "targetGlucose": 6,
  "weightKg": 72.0,
  "activityLevel": "MODERATELY_ACTIVE"
}
```

**Step 2 — Log a glucose reading:**
```
POST /glucose-readings
{
  "userId": 1,
  "glucoseValue": 8,
  "readingTag": "PRE_MEAL",
  "notes": ""
}
```

**Step 3 — Log your last insulin dose:**
```
POST /insulin-doses
{
  "userId": 1,
  "units": 4.0,
  "insulinType": "RAPID_ACTING",
  "notes": ""
}
```

**Step 4 — Ask the AI:**
```
POST /ai-suggest
{
  "userId": 1,
  "mealType": "LUNCH",
  "mealDescription": "rice and chicken curry",
  "notes": "going for a 30-min walk after lunch"
}
```

**Expected response:**
```json
{
  "advice": "CARB SUGGESTION: 50g — your glucose is slightly elevated at 8 mmol/L...\nPROTEIN SUGGESTION: 28g — based on 72kg weight at moderate activity...\nNUTRITION TIP: ...\nPATTERN ALERT: None noted",
  "inputTokensUsed": 412,
  "outputTokensUsed": 95
}
```

---

## What's Next

- [x] `PatternAnalysisService` — analyse weeks of glucose history
- [x] Feed patterns into AI context
- [x] Meal carbs and protein logging
- [x] `NightLog` morning check-in — proper overnight data collection
- [x] Food preferences per meal type + global diet type
- [x] Global error handling (`@RestControllerAdvice`)
- [x] HTML/JS frontend for testing
- [ ] Conversation history (multi-turn AI memory)
- [ ] Simple frontend

---

## Session 5 — Fixing Night Data Collection (The Right Way)

### The Problem We Fixed

The previous pattern analysis tried to detect night lows by looking at glucose readings timestamped between 10pm and 6am. This was fundamentally broken:

- Nobody logs glucose at 3am unless they're already awake because of a low
- If glucose drops silently and nobody checks, there is NO reading in the database for that window
- The data we needed simply did not exist

This is a common mistake in software — building analysis on data that won't be there in practice. The fix requires stepping back and redesigning how the data is collected.

---

### The Solution — Morning Check-In (`NightLog`)

Instead of trying to infer night events from timestamps, we explicitly ask the user every morning:

```
POST /night-log
{
  "userId": 1,
  "wakeUpGlucose": 7,        ← glucose the moment they wake up (required)
  "hadNightLow": true,        ← did it go low? yes/no (required)
  "nightLowValue": 3,         ← approximate lowest reading (optional)
  "numberOfWakeUps": 2,       ← how many times they checked/woke up
  "hadNightHigh": false,      ← did it go high? yes/no (required)
  "nightHighValue": null,
  "notes": "woke up sweating at 2am"
}
```

This is collected **once per morning** before any other entries for the day.

**Why this works:**
- The user fills it from memory and their CGM app history — much more reliable than hoping they logged at 3am
- Simple yes/no questions are easy to answer
- The wake-up glucose is a real measurement, not an inference
- Over 30 days this builds a real overnight pattern: "you've had 8 night lows this month"

---

### `NightLog` Entity Design Decisions

**`@UniqueConstraint` on `(user_id, log_date)`:**
```java
@Table(
    name = "night_logs",
    uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "log_date"})
)
```
This is a **database-level constraint** — the DB itself rejects a second submission for the same user on the same date. We also check in the service before saving, but the DB constraint is the real safety net. Always enforce uniqueness at the database level, not just in application code. Application code can have bugs; the DB constraint always fires.

**`LocalDate` not `LocalDateTime` for `logDate`:**
The night log belongs to a calendar day (e.g. "the morning of April 29"), not a specific moment in time. `LocalDate` (just year-month-day, no time) is the right type. Using `LocalDateTime` would require arbitrary time-of-day decisions and make date comparisons unnecessarily complex.

**`Boolean` (object) not `boolean` (primitive) in the DTO:**
```java
@NotNull
private Boolean hadNightLow;
```
In the request DTO we use `Boolean` (capital B — object type) so that `@NotNull` validation can detect if the field was omitted entirely from the JSON. A primitive `boolean` defaults to `false`, so you couldn't tell the difference between "user said no" and "user forgot the field."

---

### `GET /daily-status/{userId}` — The App's Starting Point

Every morning, before anything else, the app should call:
```
GET /daily-status/1

Response:
{
  "today": "2026-04-29",
  "nightLogDone": false,
  "nextStep": "Start your day: log last night's data via POST /night-log before other entries."
}
```

This tells the frontend what to show first. If `nightLogDone` is false, show the morning check-in form. If true, go straight to the day's logging.

---

### How `AiContextBuilder` Uses Night Data

The context now has a **LAST NIGHT** section at the top, before current glucose — because the overnight experience sets the baseline for how the whole day should be approached:

```
=== LAST NIGHT ===
Wake-up glucose: 7 mmol/L
Night low: YES — lowest 3 mmol/L
Night high: No
Woke up / checked: 2 time(s)
Notes: woke up sweating at 2am
```

If no night log exists for today or yesterday:
```
=== LAST NIGHT ===
WARNING: No morning check-in logged yet today.
The user has not reported overnight glucose data — factor this uncertainty into your advice.
```

The AI is explicitly told about missing data so it can be appropriately cautious in its response.

---

### Pattern Analysis Now Uses Real Night Data

**Before (broken):**
```java
// counted LOW readings timestamped between 10pm–6am — almost always zero
private long countNightLows(List<GlucoseReading> readings) {
    return readings.stream()
        .filter(r -> r.getGlucoseStatus() == GlucoseStatus.LOW)
        .filter(r -> r.getReadingTime().getHour() >= 22 || r.getReadingTime().getHour() < 6)
        .count();
}
```

**After (correct):**
```java
// counts NightLog records where the user explicitly reported a low — always accurate
nightLogRepository.countByUserIdAndHadNightLowTrueAndLogDateAfter(userId, thirtyDaysAgoDate)
```

The pattern section the AI now sees:
```
=== PERSONAL PATTERNS (last 30 days) ===
Night lows: 8 nights in 30 days
Night highs: 3 nights in 30 days
Average wake-up glucose: 7.2 mmol/L
This week — daytime lows: 2, daytime highs: 5
...
```

---

### The Daily Flow — How the App Should Be Used

```
Morning (every day)
  1. GET  /daily-status/{userId}      ← check if night log is needed
  2. POST /night-log                  ← log overnight data (required first step)

During the day (as things happen)
  3. POST /glucose-readings           ← log each reading
  4. POST /insulin-doses              ← log each dose
  5. POST /meals                      ← log each meal with carbs + protein

Before eating (whenever you want advice)
  6. POST /ai-suggest                 ← AI nutritionist response
```

---

## Concepts Learned This Session

| Concept | One-line summary |
|---|---|
| Design data collection around real behaviour | Don't assume data will exist — design for how users actually behave |
| DB-level unique constraints | `@UniqueConstraint` enforces rules the DB will never let you break |
| `LocalDate` vs `LocalDateTime` | Use `LocalDate` when you care about calendar days, not specific moments |
| `Boolean` vs `boolean` in DTOs | Object type allows `@NotNull` to catch omitted fields; primitive always has a default |
| Informing the AI about missing data | Explicitly tell the AI what data is absent — it adjusts its confidence accordingly |
| Soft enforcement vs hard blocking | `/daily-status` warns about missing night log; doesn't block the user outright |

---

## Session 6 — Food Preferences Per Meal Type

### What we built and WHY

---

### 1. The Problem With Generic AI Food Suggestions

Without knowing user preferences, the AI might suggest:
- Chicken and rice for a vegetarian
- Dal and roti for someone who wants Mediterranean food
- Oats for someone who hates oats

The AI is only as helpful as the context you give it. Preferences are a core part of personalisation.

---

### 2. Two-Level Preference Design

We separated preferences into two levels intentionally:

**Level 1 — Global (on `User` entity): `dietType`**
```java
@Enumerated(EnumType.STRING)
private DietType dietType; // VEGETARIAN, VEGAN, NON_VEGETARIAN, EGGETARIAN, PESCATARIAN
```
This is a hard constraint — if someone is vegetarian, it applies to every meal. Stored directly on the user because it never varies by meal.

**Level 2 — Per meal slot (`UserFoodPreference` entity):**
```java
private MealType mealType;      // BREAKFAST / LUNCH / DINNER / SNACK
private String preferredFoods;  // "oats, banana, peanut butter"
private String avoidFoods;      // "gluten, processed sugar"
private String cuisinePreference; // "South Indian"
private String notes;
```
People genuinely eat differently at different meals — light breakfast, heavy lunch, specific cuisines at different times. Storing preferences per meal slot captures that.

---

### 3. Upsert Pattern in `FoodPreferenceService`

```java
UserFoodPreference pref = preferenceRepository
    .findByUserIdAndMealType(userId, request.getMealType())
    .orElse(UserFoodPreference.builder().user(user).mealType(request.getMealType()).build());

// overwrite fields regardless of whether it's new or existing
pref.setPreferredFoods(request.getPreferredFoods());
// ...
preferenceRepository.save(pref);
```

This is the **upsert pattern** — "update if exists, insert if not." A single `POST /users/{id}/food-preferences` call handles both cases. The caller doesn't need to know whether the preference already exists. `save()` in Spring Data JPA checks: if the entity has an ID → UPDATE; if ID is null → INSERT.

---

### 4. How Preferences Are Ordered in the AI Context

```
=== FOOD PREFERENCES ===
Diet type: VEGETARIAN

THIS MEAL (LUNCH) — prioritise these:
  Preferred foods: rice, dal, rajma, vegetables
  Avoid: onion, garlic
  Cuisine: North Indian
  Notes: prefer low-glycaemic options

BREAKFAST: oats, banana, peanut butter toast | avoid: gluten
DINNER: roti, paneer, salad
```

The current meal's preferences are shown first with full detail — the AI is told to prioritise them. Other meal preferences follow as context (they're relevant for understanding this person's overall eating style).

---

### How to Set Preferences

**At account creation** — include `dietType` in `POST /users`:
```json
{
  "name": "Yash",
  "weightKg": 72,
  "activityLevel": "MODERATELY_ACTIVE",
  "dietType": "NON_VEGETARIAN"
}
```

**Set or update meal preferences any time:**
```
POST /users/1/food-preferences
{
  "mealType": "BREAKFAST",
  "preferredFoods": "oats, eggs, banana, peanut butter",
  "avoidFoods": "processed sugar",
  "cuisinePreference": "Western",
  "notes": "prefer high protein breakfasts"
}
```

Call the same endpoint again with the same `mealType` to update it — the old values are replaced.

**View all preferences:**
```
GET /users/1/food-preferences
```

---

### What the AI Now Knows Before Suggesting Food

Each `/ai-suggest` call now includes:
- User's global diet type (hard constraint)
- Preferred foods for the specific meal being planned
- Foods to avoid for that meal
- Cuisine preference for that meal
- Other meal preferences (for overall eating style context)
- Current glucose, night log, insulin history, patterns

This is a complete picture. The AI can now give suggestions like:
> "CARB SUGGESTION: 45g — your glucose is slightly high (8 mmol/L). Given your North Indian preference and vegetarian diet, consider dal chawal with less rice than usual. Avoid the garlic naan today."

---

## Concepts Learned This Session

| Concept | One-line summary |
|---|---|
| Two-level preference design | Global constraints (diet type) separate from per-meal preferences |
| Upsert pattern | `findOrNew` + `save()` — handles create and update with one endpoint |
| `@UniqueConstraint` on `(user_id, meal_type)` | Ensures one preference row per user per meal type |
| Context ordering in AI prompts | Put most relevant information first — AI weighs earlier content more |
| Free-text preference fields | Flexible enough for any food culture; structured enough to be useful |

---

## Session 7 — Global Error Handling + Frontend

### 1. `@RestControllerAdvice` — Global Error Handling

**Before:** Any exception (user not found, duplicate night log, bad JSON) caused Spring to return either an HTML error page or a raw Java stack trace. Neither is useful in a REST API.

**After:** One class catches every exception across every controller and returns clean JSON:
```json
{ "error": "Night log for today already submitted.", "status": 409, "timestamp": "2026-04-29T09:15:00" }
```

**The four cases handled:**

| Exception | When it happens | HTTP status |
|---|---|---|
| `RuntimeException` | "User not found", our own validation errors | 400 |
| `MethodArgumentNotValidException` | `@NotNull`/`@Positive` validation fails | 400 |
| `DataIntegrityViolationException` | DB unique constraint broken (duplicate night log) | 409 |
| `HttpMessageNotReadableException` | Client sent malformed JSON | 400 |
| `Exception` | Anything unexpected | 500 |

**`@RestControllerAdvice` vs `@ControllerAdvice`:**
`@ControllerAdvice` handles exceptions from controllers. The `@Rest` prefix adds `@ResponseBody` to every handler method — meaning the return value is serialised to JSON automatically, same as `@RestController`.

**Why have a catch-all `Exception` handler?**
Unexpected bugs happen. Without it, Spring falls back to the Whitelabel Error Page (HTML). With it, even unknown exceptions return JSON, which is consistent and parseable by the frontend.

---

### 2. The Frontend — How Spring Serves Static Files

Spring Boot automatically serves files placed in `src/main/resources/static/` at the root URL:
- `static/index.html` → `http://localhost:8081/`
- `static/style.css`  → `http://localhost:8081/style.css`
- `static/app.js`     → `http://localhost:8081/app.js`

No configuration needed. The `ApiKeyInterceptor` only intercepts requests handled by controllers — static file serving bypasses it, so the HTML page loads without a key.

**No CORS issues** because the frontend and API are on the same origin (`localhost:8081`). CORS only applies when the frontend is on a different domain/port than the API.

---

### 3. Frontend Architecture — Vanilla JS, No Framework

Deliberately no React, Vue, or Angular. For a learning/testing frontend:
- Zero build step — just save and refresh
- Easy to read and modify
- Nothing to install

**The `api()` utility function** is the core of the JS:
```js
async function api(method, path, body) {
    const opts = {
        method,
        headers: { 'Content-Type': 'application/json', 'X-Api-Key': apiKey() }
    };
    if (body) opts.body = JSON.stringify(body);
    const res  = await fetch(path, opts);
    const data = await res.json();
    return { ok: res.ok, status: res.status, data };
}
```
Every API call in the app goes through this. The `X-Api-Key` header is attached automatically. Errors are caught and returned as `{ ok: false, data: { error: ... } }` so every caller can handle them the same way.

**Why `async/await`?** It makes asynchronous code read like synchronous code. `fetch()` returns a Promise — without `await`, you'd need `.then()` chains. `async/await` is cleaner and easier to debug.

**`null` for empty optional fields:**
```js
notes: val('g-notes') || null
```
If the input is empty, `val()` returns `""`. `"" || null` evaluates to `null`. Sending `null` in JSON means the field is absent — the backend ignores it. Sending `""` would store an empty string in the DB, which is not the same thing.

---

### 4. How to Use the Frontend

1. Start the Spring Boot app
2. Open `http://localhost:8081` in your browser
3. The API key is pre-filled as `diabetes-local-dev-key`
4. **User tab** — create a user first. The User ID auto-fills in the top bar.
5. **Food Prefs tab** — set preferences for each meal type
6. **Daily Status tab** — check if night log is needed
7. **Night Log tab** — submit morning check-in
8. **Glucose tab** — log readings throughout the day
9. **Insulin tab** — log each dose
10. **Meal tab** — log what you ate
11. **AI Suggest tab** — fill in what you're planning to eat → get AI advice

Green response = success. Red response = error (the error message tells you exactly what went wrong).

---

## Concepts Learned This Session

| Concept | One-line summary |
|---|---|
| `@RestControllerAdvice` | One class catches all exceptions from all controllers |
| `@ExceptionHandler` | Maps a specific exception type to a handler method |
| `DataIntegrityViolationException` | Spring wraps DB constraint violations in this — catch it for 409 responses |
| Static file serving | Files in `src/main/resources/static/` are served automatically by Spring Boot |
| Same-origin — no CORS | Frontend and API on the same port = no cross-origin restrictions |
| `async/await` | Makes Promise-based fetch calls read like synchronous code |
| `value || null` in JS | Converts empty string to null — important for optional API fields |

---

## Session 4 — Pattern Analysis + Meal Nutrition Logging

### What we built and WHY

---

### 1. Added `carbsGrams` and `proteinGrams` to `MealLog`

**Before:** `MealLog` only stored the meal name and type — no nutritional data.

**After:** Two new optional fields:
```java
@PositiveOrZero
private Double carbsGrams;

@PositiveOrZero
private Double proteinGrams;
```

**Why optional (`Double`, not `double`):**
`double` (primitive) defaults to 0.0 — you can't tell if the user entered 0 or just skipped the field. `Double` (object) defaults to `null`, which means "not provided." This distinction matters when the AI analyses meal history — a null means "unknown," a 0 means "zero carbs."

**Why this data matters long-term:**
Once users log their carbs and protein consistently, the app can learn which foods they typically eat and give better suggestions. "Last time you had rice you logged 60g carbs and your glucose went HIGH — consider 45g this time."

---

### 2. Fixed `MealLogRepository`

**Before (broken):**
```java
Optional<MealLog> findByName(String name);  // no field called "name" on MealLog
```

**After:**
```java
Optional<MealLog> findByMealName(String mealName);  // correct field name
List<MealLog> findByUserIdAndMealTimeAfter(Long userId, LocalDateTime since);
```

The first fix prevents a startup exception. The second is a new derived query method for pattern analysis — it fetches all meals for a user after a given timestamp.

---

### 3. `PatternAnalysisService` — How the Agent Learns About You

This is the personalisation engine. It analyses your historical glucose data and produces a `PatternSummary` object. The AI then uses that summary to give advice specific to your body's patterns.

**What it calculates:**

| Pattern | How it's calculated |
|---|---|
| Night lows | Count LOW readings where hour is 22–6, last 30 days |
| Weekly lows/highs | `countByUserIdAndGlucoseStatusAndReadingTimeAfter` (derived query) |
| 7-day average | `AVG(glucoseValue)` JPQL query |
| Recent trend | Compare avg of last 2 readings vs avg of readings 3–5 |
| Time-of-day averages | Group readings by hour into 4 buckets, compute avg in Java |
| Highest-risk meal type | For each meal, check if glucose went HIGH 30min–2h later |

**Key design decision — compute in Java, not SQL:**
For the time-of-day averages and meal spike analysis, we fetch all readings and process them in Java rather than writing complex SQL GROUP BY + CASE queries.

Why? For a personal health app a user will have at most a few hundred readings per month — Java processing is instant. Complex SQL is harder to read, harder to debug, and PostgreSQL-specific (breaks if you ever switch databases). Simple Java loops are more readable and maintainable here.

This is a real engineering trade-off: SQL wins for large datasets, Java wins for small datasets where readability matters more.

---

### 4. The Meal Spike Detection Algorithm

```java
for (MealLog meal : recentMeals) {
    List<GlucoseReading> postMeal = glucoseReadingRepository.findReadingsBetween(
        userId,
        meal.getMealTime().plusMinutes(30),  // 30min delay for food absorption
        meal.getMealTime().plusHours(2)       // 2h window
    );
    boolean spiked = postMeal.stream()
        .anyMatch(r -> r.getGlucoseStatus() == GlucoseStatus.HIGH);
    if (spiked) spikeCounts.get(type)[1]++;
}
```

Why wait 30 minutes? Food typically takes 20–40 minutes to start raising blood glucose. A HIGH reading immediately after eating was probably rising before the meal.

The result: `DINNER (67% spike rate)` — meaning 2 out of every 3 dinners were followed by a HIGH reading. The AI can now warn the user specifically about dinner and suggest lower-carb options.

---

### 5. `PatternSummary` — A POJO, Not an Entity

```java
@Data
@Builder
public class PatternSummary {
    private long nightLowsLast30Days;
    private String recentTrend;
    private Double morningAvg;
    // ...
}
```

Notice: no `@Entity`, no `@Id`, no `@Table`. This is a plain Java object (POJO). It exists only in memory, computed fresh on every `/ai-suggest` call. We don't store it in the database because:
- It's derived data — you can always recompute it from the raw readings
- Storing computed summaries means you have to keep them in sync when new readings arrive
- For now, computing fresh is fast enough

---

### 6. What the AI Context Now Looks Like

Before patterns, the AI saw: current glucose, last dose, meal plan.

After patterns, the AI sees:
```
=== PERSONAL PATTERNS (last 30 days) ===
Night lows (10pm–6am): 4 episodes
This week — lows: 2, highs: 6
7-day average glucose: 8.3 mmol/L
Recent trend (last 5 readings): RISING
Highest post-meal spike risk: DINNER (67% spike rate)
Average glucose by time of day:
  Morning   (06–12): 6.9 mmol/L
  Afternoon (12–18): 8.1 mmol/L
  Evening   (18–22): 9.4 mmol/L
  Night     (22–06): 7.2 mmol/L
```

This transforms the AI from a generic nutritionist into a coach that actually knows your history. The "PATTERN ALERT" section of the response now has real data to work with.

---

### 7. `EnumMap` — the Right Map for Enum Keys

```java
Map<MealType, int[]> spikeCounts = new EnumMap<>(MealType.class);
```

When your map keys are enum values, always use `EnumMap` instead of `HashMap`. It's implemented as a simple array internally — faster lookups, less memory, and iteration order matches the enum declaration order. A small detail, but the right tool for the job.

---

## Concepts Learned This Session

| Concept | One-line summary |
|---|---|
| `Double` vs `double` | Object type can be null (unknown) — primitive defaults to 0 (ambiguous) |
| Compute in Java vs SQL | For small personal datasets, Java loops beat complex SQL for readability |
| Post-meal spike window | Check glucose 30min–2h after eating — not immediately |
| POJO vs Entity | Not everything needs to be persisted; derived data can live in memory |
| `EnumMap` | Always use over `HashMap` when keys are enum values |
| Pattern-based personalisation | The more history the agent has, the more personalised its advice |

---

## Session 3 — Switching to Gemini + Securing the API

### What we built and WHY

---

### 1. The Security Problem — Never Paste Keys in Chat or Code

An API key is like a password. If someone gets it they can make calls billed to your account.

**Three places keys must NEVER live:**
- Hardcoded in source code (anyone who sees the repo sees the key)
- In chat messages (this conversation is not encrypted end-to-end)
- In a properties file that gets committed to git

**The safe pattern — environment variables:**
```
application.properties:
gemini.api.key=${GEMINI_API_KEY}
```
The `${VARIABLE_NAME}` syntax tells Spring Boot: "read this value from the operating system's environment variables at runtime." The actual key never touches the code.

**How to set it in IntelliJ:**
Run → Edit Configurations → select your Main class → Environment Variables → click the folder icon → add:
```
GEMINI_API_KEY = your-actual-key-here
```

The key lives only on your machine, in memory at runtime. It never touches any file.

---

### 2. Why We Added `.env` and `secrets.properties` to `.gitignore`

`.gitignore` tells git which files to never track. We added:
```
.env
secrets.properties
application-secrets.properties
```

This means even if someone accidentally creates one of these files with real credentials, git will refuse to commit it. A safety net.

---

### 3. Switched from Anthropic to Google Gemini

Anthropic's API key requires a credit card. Gemini's free tier (1,500 requests/day on `gemini-1.5-flash`) requires only a Google account.

**The key structural difference between the two APIs:**

| | Anthropic | Gemini |
|---|---|---|
| Auth | `x-api-key` header | `?key=` query parameter in URL |
| System prompt | top-level `"system"` field | `"system_instruction"` object |
| User message | `messages: [{role, content}]` | `contents: [{parts: [{text}]}]` |
| Response text | `content[0].text` | `candidates[0].content.parts[0].text` |
| Token counts | `usage.input_tokens` | `usageMetadata.promptTokenCount` |

Both follow the same concept — you send a system prompt + user message, you get text back. The JSON shape is just different.

**The Gemini API call:**
```java
geminiRestClient
    .post()
    .uri("/v1beta/models/{model}:generateContent?key={key}", MODEL, geminiApiKey)
    .body(geminiRequest)
    .retrieve()
    .body(GeminiResponse.class);
```

URI template variables `{model}` and `{key}` are filled in by Spring's `RestClient` automatically. Clean, no string concatenation.

---

### 4. Endpoint Security — `HandlerInterceptor` Pattern

**The problem:** Your API is running on a public port. Anyone who knows the URL can call it and use up your Gemini quota.

**The solution:** Every request must include a secret header:
```
X-Api-Key: diabetes-local-dev-key
```

If the header is missing or wrong, the server returns `401 Unauthorized` before the controller ever runs.

**`ApiKeyInterceptor.java` — how it works:**
```java
@Component
public class ApiKeyInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, ...) {
        String provided = request.getHeader("X-Api-Key");
        if (expectedKey.equals(provided)) {
            return true;  // ✅ allow — controller runs normally
        }
        response.setStatus(401);
        response.getWriter().write("{\"error\": \"...\"}");
        return false;     // ❌ block — controller never runs
    }
}
```

`HandlerInterceptor` is Spring MVC's way of running code BEFORE and AFTER every request. `preHandle` returning `false` short-circuits the entire request — the controller method is never called.

**`WebConfig.java` — wiring the interceptor:**
```java
@Configuration
public class WebConfig implements WebMvcConfigurer {
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(apiKeyInterceptor)
                .addPathPatterns("/**")       // all endpoints
                .excludePathPatterns("/app"); // except the health check
    }
}
```

`WebMvcConfigurer` is an interface Spring provides to customise the web layer. You override only the methods you need.

---

### 5. The Nested Static Class Pattern in `GeminiResponse`

```java
@Data
public class GeminiResponse {

    private List<GeminiCandidate> candidates;

    @Data
    public static class GeminiCandidate {   // ← nested class
        private GeminiContent content;
    }

    @Data
    public static class GeminiUsageMetadata { // ← nested class
        private int promptTokenCount;
    }
}
```

`GeminiCandidate` and `GeminiUsageMetadata` are only ever used inside `GeminiResponse`. Nesting them as `static` inner classes keeps related code together without creating extra files. `static` means they don't need an instance of `GeminiResponse` to exist — Jackson can construct them independently during deserialisation.

---

### How to Test With the API Key Header

Every request now needs the header. In Postman: Headers tab → add `X-Api-Key` : `diabetes-local-dev-key`

In curl:
```bash
curl -X POST http://localhost:8081/ai-suggest \
  -H "Content-Type: application/json" \
  -H "X-Api-Key: diabetes-local-dev-key" \
  -d '{"userId":1,"mealType":"LUNCH","mealDescription":"rice and chicken","notes":""}'
```

---

## Concepts Learned This Session

| Concept | One-line summary |
|---|---|
| Environment variables | Store secrets in OS memory at runtime, never in files |
| `${VAR:default}` in properties | Read env var, fall back to default if not set |
| `.gitignore` for secrets | Tell git never to track files containing credentials |
| `HandlerInterceptor` | Run code before every request — used for auth, logging, rate limiting |
| `preHandle` returning false | Stops the request — controller never executes |
| `WebMvcConfigurer` | Spring hook to customise the web layer (interceptors, CORS, etc.) |
| Gemini vs Anthropic API shape | Same concept, different JSON structure — DTOs adapt to both |
| Nested static classes | Group related small classes inside the parent they belong to |

---

## Concepts Learned This Session

| Concept | One-line summary |
|---|---|
| AI Agent pattern | Role (system prompt) + Context (DB data) + Rules = personalised AI |
| `@Configuration` + `@Bean` | Define shared objects once, let Spring inject them everywhere |
| `@Value` | Read values from application.properties into any Spring bean |
| `RestClient` | Spring Boot 3.2+ HTTP client — synchronous, clean, no extra dependency |
| `@JsonProperty` | Map snake_case JSON keys to camelCase Java fields |
| Java Text Blocks `"""` | Multi-line strings — ideal for writing prompts |
| System prompt | The AI's job description — defines role, rules, and output format |
| Context window | The data you feed the AI — richer context = better personalisation |
| Token usage | Every API call costs tokens; input tokens are cheaper than output tokens |

---

## Concepts Learned This Session

| Concept | One-line summary |
|---|---|
| `@SpringBootApplication` | Triggers Spring's auto-scan and boot sequence |
| `@Id` on JPA entity | Every DB table needs a primary key — JPA enforces this |
| Spring Data Derived Queries | Method names like `findTopByUserIdOrderByDesc` generate SQL automatically |
| `@Query` JPQL | Write custom queries using class names (not table names) |
| `@RequestBody` vs `@RequestParam` | Body = JSON object in POST, Param = URL query string |
| `@Enumerated(EnumType.STRING)` | Store enum names not numbers to avoid data corruption |
| DTO pattern | Separate input/output shapes from internal entity model |
| Builder pattern | Readable object construction, no positional constructor args |

---

## Session 8 — Pre/Post Meal Differentiation + Hypo Risk Score + Exercise Alerts

### What we changed and WHY

The user noticed a fundamental UX problem: the AI was asking "what do you plan to eat?" even when the user had already finished their meal. After eating, the right questions are completely different — *what will my glucose do now?* and *when can I exercise?* — not *how many carbs should I eat?*

We also implemented the **Hypo Risk Score**, a 0–100 safety indicator calculated before every AI call, and **Exercise Pre-load Alerts** that trigger automatically when exercise is mentioned in notes and glucose is in a risky range.

---

### 1. Pre/Post Meal Context — Different Prompts for Different Situations

**The problem:** One AI system prompt tried to do both pre-meal and post-meal advice. This is like asking a nutritionist to give meal suggestions to someone who already ate — it doesn't make sense.

**What we added:**
`AiSuggestRequestDto` — new field:
```java
private String mealContext = "PRE_MEAL";  // or "POST_MEAL"
```

`AiSuggestionService` — two distinct system prompts:

**PRE_MEAL prompt** produces:
```
CARB TARGET: Xg — reason
PROTEIN TARGET: Xg — reason
NUTRITION TIP: ...
EXERCISE NOTE: ...
PATTERN ALERT: ...
```

**POST_MEAL prompt** produces:
```
CARB ASSESSMENT: was the meal appropriate?
GLUCOSE OUTLOOK: what will happen to BG in 1-2 hours?
EXERCISE WINDOW: when and what exercise is safe?
NEXT MEAL TIP: what to adjust next time?
PATTERN ALERT: ...
```

**Why two prompts instead of one?** The AI's job is fundamentally different. Pre-meal: plan ahead. Post-meal: analyse and recover. Mixing them in one prompt leads to irrelevant advice.

**The key line in AiSuggestionService:**
```java
boolean isPostMeal = "POST_MEAL".equalsIgnoreCase(request.getMealContext());
String systemPrompt = isPostMeal ? POST_MEAL_PROMPT : PRE_MEAL_PROMPT;
```

---

### 2. Hypo Risk Score — A 0-100 Safety Indicator

**What is a hypo?** Hypoglycaemia (low blood glucose) is the most immediate danger for T1D patients. It can cause confusion, unconsciousness, or seizures if severe. Every meal decision has to account for this risk.

**New class:** `HypoRiskService.java` — calculates the score from 5 independent factors:

| Factor | What it measures | Max points |
|---|---|---|
| Current glucose | How low is BG right now? | 30 |
| Glucose trend | Is it falling rapidly? | 25 |
| Recent rapid insulin | Insulin active in system = higher risk | 20 |
| Night lows (last 7 days) | Pattern of hypos = systemic risk | 15 |
| Activity level | Active people burn glucose faster | 10 |
| **Total** | | **100** |

**Risk bands:**
| Score | Level | Colour |
|---|---|---|
| 0–25 | LOW | Green |
| 26–50 | MODERATE | Yellow |
| 51–75 | HIGH | Orange |
| 76–100 | VERY HIGH | Red |

**Why include it in the AI context?**
The score is appended to the context string sent to the AI, so it can adjust its carb recommendation. For example: with a HIGH risk score and glucose of 5, the AI should recommend more carbs than it would at the same glucose level with a LOW risk score (because recent rapid insulin or a falling trend is making a hypo more likely).

**New DTO:** `HypoRiskResult.java`
```java
// score, level, factors (human-readable list), currentGlucose
new HypoRiskResult(42, "MODERATE", List.of("glucose trending down", "rapid insulin 80 min ago"), 7)
```

**In the response:** `AiSuggestResponseDto` now returns `hypoRiskScore`, `hypoRiskLevel`, `hypoRiskFactors` — the frontend shows a coloured badge.

---

### 3. Exercise Pre-load Alert — Automatic Safety Warning

**What it does:** If the user mentions exercise in their notes (walk, run, gym, workout, etc.) AND their glucose creates a risk, the system returns an `exerciseAlert` string in the response.

**The glucose thresholds:**
```
glucose ≤ 3:  STOP — treat hypo before any exercise
glucose 4-5:  Eat 15g fast carbs, wait 15 min, light walking only
glucose 6-9:  Safe for exercise (no alert)
glucose 10-14: Moderate exercise only — no high intensity
glucose > 14:  Avoid exercise — glucose too high
```

**The detection:** `HypoRiskService.exerciseAlert()` checks for exercise keywords in the notes:
```java
t.contains("exercise") || t.contains("walk") || t.contains("run") || t.contains("gym") ...
```

**Why not always show it?** If the user doesn't mention exercise, they don't need exercise advice. Showing it always would add noise. Only relevant when explicitly triggered.

---

### 4. AiContextBuilder — Updated Build Signature

`build()` now takes two extra parameters:
```java
public String build(User user, String mealType, String mealDescription,
                    String extraNotes, boolean isPostMeal, HypoRiskResult hypoRisk)
```

**New section added to every context:**
```
=== HYPO RISK SCORE ===
Score: 42/100 (MODERATE)
Factors driving the score: glucose trending down, rapid insulin 80 min ago
ACTION: Note the elevated risk when sizing carb recommendations.
```

**Last section changes based on context:**
- `isPostMeal = false` → "=== MEAL BEING PLANNED ==="
- `isPostMeal = true`  → "=== MEAL JUST EATEN ==="

---

### 5. Frontend Changes

**Dashboard (index.html + app.js + style.css):**
- New "BEFORE OR AFTER EATING?" dropdown added to AI tab
- Hypo risk badge appears below the submit button — coloured green/yellow/orange/red
- Exercise alert banner appears in amber when triggered
- `mealContext` is sent in the request body

**Voice assistant (voice.html):**
- New step `MEAL_CONTEXT` asks: *"Have you already eaten, or are you about to eat?"*
- Parses "already ate / about to eat" from speech
- `MEAL_DESC` question changes dynamically: "What did you eat?" vs "What are you planning to eat?"
- Hypo risk score is spoken aloud after the AI responds
- Exercise alert is spoken first if present

---

### Concept Summary — Session 8

| Concept | One-line summary |
|---|---|
| System prompt engineering | Two different prompts = two completely different AI behaviours |
| Risk scoring | Weighted multi-factor score — each factor adds points independently |
| Contextual AI advice | Injecting a computed risk score into the context shifts AI recommendations |
| Defensive UX | Show exercise alerts only when relevant (exercise mentioned + glucose risky) |
| State machine step injection | Voice assistant inserts a new step dynamically between existing steps |

---

## Session 9 — Backdated Glucose Readings + Current Glucose Display on AI Tab

### What we changed and WHY

Two UX issues were reported:

1. **Backdating**: If a user forgot to log a glucose reading immediately, it was impossible to log it with the correct time — the backend always used `LocalDateTime.now()`. This caused the AI to see wrong timestamps and the pattern analysis to misattribute readings to the wrong time-of-day bucket.

2. **Transparency**: The AI Suggest tab gave no indication of what glucose reading the AI would use. Users didn't know if the AI had fresh data or stale data (or none at all).

---

### 1. Optional `readingTime` field in glucose logging

**GlucoseReadingRequestDto** — new field:
```java
private LocalDateTime readingTime;  // null means "use current time"
```

**GlucoseReadingService** — new logic:
```java
LocalDateTime time = (request.getReadingTime() != null)
        ? request.getReadingTime()
        : LocalDateTime.now();
```

**Why not make it required?** For fresh readings (the most common case), forcing the user to pick a time is annoying. By making it optional with a sensible default, we get the best of both worlds.

**Frontend datetime input:** HTML's `datetime-local` input type sends `"2024-06-15T14:30"` (no seconds). But Java's `LocalDateTime` expects seconds too. We handle this in JS by appending `:00`:
```js
readingTime: timeRaw ? timeRaw + ':00' : null
```
This avoids needing a custom Jackson deserializer.

The field also pre-fills with the current time when you switch to the Glucose tab — so for live readings you can just click Log without touching the field.

---

### 2. New endpoint: GET /glucose-readings/latest/{userId}

Added a `getLatest()` method to `GlucoseReadingService` and exposed it via the controller:

```java
@GetMapping("/glucose-readings/latest/{userId}")
public ResponseEntity<GlucoseReadingResponseDto> latestGlucose(@PathVariable Long userId) {
    return glucoseReadingService.getLatest(userId)
            .map(ResponseEntity::ok)
            .orElse(ResponseEntity.noContent().build());  // 204 if no readings yet
}
```

**Why 204 instead of 404?** "No reading" is not an error — it's a valid empty state for a new user. 204 No Content is the correct HTTP status for "the resource exists but has no data right now".

---

### 3. Current glucose card on the AI Suggest tab

The AI tab now shows a prominent card:

```
Current glucose the AI will use
7 mmol/L                         [Refresh]
NORMAL · PRE MEAL · logged 14:30, 15 Jun
```

- Auto-fetches when you switch to the AI tab
- Also refreshes automatically after you log a new reading on the Glucose tab
- Colour-coded: red for LOW, green for NORMAL, amber for HIGH
- Shows "No reading logged yet" if empty, guiding the user to log one first

**Why fetch on tab switch?** The user might be jumping between tabs to log data then get advice. Auto-fetching means they always see fresh data without needing to press a button.

---

### Concept Summary — Session 9

| Concept | One-line summary |
|---|---|
| Optional fields with defaults | `null` means "I don't have a value, use your best default" |
| 204 vs 404 | 204 = no content (expected empty); 404 = not found (unexpected missing) |
| `datetime-local` HTML input | Browser date+time picker, sends "YYYY-MM-DDTHH:mm" — must add `:00` for Java |
| Auto-refresh on tab switch | Hook into `showTab()` to fetch fresh data when entering a tab |
| Data transparency | Show users exactly what data the AI will use — reduces confusion and distrust |

---

## Session 10 — Bedtime Sleep Safety Feature

### The Problem We're Solving

For people with Type 1 Diabetes, the most dangerous part of the day is sleep. When you sleep:
- You can't feel symptoms of going low (hypoglycaemia)
- No one is there to help you
- Your body is fasting for 7–9 hours

The biggest fear is going to bed with a safe glucose level (e.g. 7 mmol/L) but waking up at 2 AM shaking at 3 mmol/L — or not waking up at all in severe cases.

The challenge: everyone's body drops glucose overnight at a different rate. Some people drop 2 mmol/L, some 5 mmol/L. Some always go low if they take evening insulin, some never do. You can't give one-size-fits-all advice.

**Our solution:** Day 1 — use clinical T1D guidelines. Every night after that — use the user's own sleep history data to build a personalized prediction model.

---

### What We Built

#### 1. New Entity — `BedtimeLog.java`

A new database table that captures what a user's state is right before bed each night.

```java
@Entity
@Table(name = "bedtime_logs",
       uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "log_date"}))
public class BedtimeLog {
    private Integer bedtimeGlucose;       // e.g. 7 mmol/L
    private Integer minutesSinceLastMeal; // e.g. 120
    private Double  lastMealCarbs;        // e.g. 45.0 grams
    private String  lastMealName;         // e.g. "pasta"
    private String  notes;
    private LocalDate logDate;            // the calendar date (for matching next morning)
    private LocalDateTime logTime;        // exact timestamp
}
```

**Why `@UniqueConstraint` on `user_id` + `log_date`?**
We only want ONE bedtime record per user per night. If the user submits the form at 10 PM and then again at 11 PM (after eating a snack), it should UPDATE the record, not create a duplicate. The unique constraint enforces this at the database level — JPA will throw an exception rather than create two rows for the same night.

**Why store `logDate` separately from `logTime`?**
The date is used as a KEY for matching: "bedtime on night X → morning on day X+1". The timestamp is used for calculating minutes since last meal. Keeping them separate makes the matching query simple and fast.

#### 2. New Service — `BedtimeService.java`

Handles the upsert (insert-or-update) pattern and auto-fills meal timing.

```java
BedtimeLog log = bedtimeLogRepository
    .findByUserIdAndLogDate(user.getId(), today)  // look for today's record
    .orElse(BedtimeLog.builder()...build());       // create new if none found

bedtimeLogRepository.save(log); // INSERT if new, UPDATE if found
```

**Why `orElse(new entity)` instead of checking `if exists`?**
This is the JPA upsert idiom. If a record exists, `findByUserIdAndLogDate` returns it — you modify and save it. If not, you save a new one. Spring JPA's `save()` uses the presence of an `id` to decide: `id == null` → `INSERT`, `id != null` → `UPDATE`. Clean and concise.

**Auto-fill from most recent MealLog:**
```java
if (log.getMinutesSinceLastMeal() == null || log.getLastMealCarbs() == null) {
    mealLogRepository.findTopByUserIdOrderByMealTimeDesc(userId).ifPresent(meal -> {
        if (log.getMinutesSinceLastMeal() == null) {
            long mins = ChronoUnit.MINUTES.between(meal.getMealTime(), LocalDateTime.now());
            log.setMinutesSinceLastMeal((int) mins);
        }
        if (log.getLastMealCarbs() == null) log.setLastMealCarbs(meal.getCarbsGrams());
        if (log.getLastMealName()  == null) log.setLastMealName(meal.getMealName());
    });
}
```

**Why auto-fill?** Users shouldn't need to manually track "I ate 3 hours ago." We already have that data in `MealLog`. `findTopByUserIdOrderByMealTimeDesc` means "the most recent meal logged by this user." We compute the gap as `ChronoUnit.MINUTES.between(mealTime, now)`. This is the **principle of smart defaults** — the system does the calculation so the user doesn't have to.

**Why lambda + setter instead of reassigning a local variable?**
Java requires that variables used inside a lambda be "effectively final" (not reassigned after creation). This means you can't write `minutes = ...` inside a lambda if `minutes` is a local variable declared outside it. The workaround: use setters on an object reference. The object reference `log` is final (not reassigned), but the object's internal state can change via setters. This is a common Java 8+ pattern.

#### 3. New Service — `BedtimePredictionService.java`

This is the "learning" brain. It reads historical data to predict tonight's outcome.

**Algorithm:**
```
1. Load all BedtimeLogs for this user (oldest to newest)
2. For each BedtimeLog on date X, look up the NightLog for date X+1
   (NightLog = next morning's wake-up entry)
3. Record the pair: (bedtime BG, morning BG, had night low)
4. Filter: keep only nights where bedtime BG was within ±2 mmol/L of tonight's BG
   → "similar nights" = same glucose territory
5. If not enough similar nights yet, fall back to ALL nights
6. Compute: avgDrop = average(bedtime − morning)
            lowRate = percentage of nights where hadNightLow = true
            predicted = tonight's BG − avgDrop
7. Risk label: ≥50% low rate → HIGH, ≥20% → MODERATE, else LOW
```

```java
record Night(int bedtime, int morning, boolean hadLow) {}
// Java 16+ "records" — immutable data containers, like a struct
// Equivalent to a class with final fields + constructor + getters + equals/hashCode
```

**Why ±2 mmol/L tolerance?**
We want nights that are "metabolically similar" — same glucose range, so the body's overnight behaviour will be comparable. A night starting at 8 mmol/L vs 14 mmol/L will look completely different. The ±2 window is a reasonable clinical grouping.

**Why fall back to all nights?**
On day 1, or if the user always starts at an unusual BG, there may be NO similar nights. Falling back to all nights gives an estimate (slightly less accurate) rather than saying "can't predict." Better a rough estimate than no estimate.

**Why use `buildContextSection()` returning a String?**
The prediction is injected directly into the AI prompt as a pre-formatted text block. The AI reads it as context, just like it reads the user's glucose history. This is the **context injection pattern** — you shape what the AI knows before it starts thinking.

#### 4. Modified — `AiSuggestionService.java`

Added a third system prompt: `BEDTIME_PROMPT`.

**Three prompts, three output formats:**
| Context | System Prompt | Output Format |
|---|---|---|
| PRE_MEAL | "You are a T1D meal advisor — help choose what to eat" | MEAL RECOMMENDATION / INSULIN GUIDANCE / TIMING ADVICE |
| POST_MEAL | "You are a T1D outcomes analyst — explain what will happen" | GLUCOSE PREDICTION / EXERCISE WINDOW / CORRECTION GUIDANCE |
| BEDTIME | "You are a T1D sleep safety advisor — is it safe to sleep?" | SLEEP SAFETY / BEDTIME SNACK / SNACK SUGGESTION / NIGHT LOW RISK / MORNING OUTLOOK |

**Why three separate system prompts instead of one big one?**
The system prompt tells the AI its "role" — what it's trying to do and how to format the response. A PRE_MEAL advisor and a BEDTIME advisor have completely different goals. One big prompt would confuse the AI (do I suggest food to eat? or food to avoid? or whether to sleep?) and produce inconsistent responses. Separate prompts = clear role per context.

**Bedtime context injection in the AI call:**
```java
boolean isBedtime = "BEDTIME".equalsIgnoreCase(request.getMealContext());
if (isBedtime) {
    BedtimeLog latest = bedtimeLogRepository.findTopByUserIdOrderByLogDateDesc(userId);
    String prediction = bedtimePredictionService.buildContextSection(userId, latest.getBedtimeGlucose());
    bedtimeSection = "Bedtime glucose: " + latest.getBedtimeGlucose() + " mmol/L\n" + prediction;
}
```

#### 5. Frontend — New "🛏️ Bedtime" Tab

Added to `index.html`:
- Form: bedtime glucose, minutes since last meal (optional, auto-filled), last meal carbs, meal name, notes
- "Get Sleep Advice" button → calls `getBedtimeAdvice()` in `app.js`
- Auto-fill notice: shown when meal data was auto-computed from MealLog
- Prediction badge: shows hypo risk score + level with colour coding
- Advice section: shows AI response in the familiar green card format

**`getBedtimeAdvice()` flow in `app.js`:**
```
1. POST /bedtime-log  → save tonight's state (with auto-fill)
2. Back-populate form if meal was auto-filled (so user sees what data was used)
3. POST /ai-suggest with mealContext=BEDTIME
4. Display: prediction badge + AI advice
```

**Why save the bedtime log BEFORE calling AI?**
The AI call itself queries the database to build the prediction context. If you called AI first, the record wouldn't exist yet, and the prediction would be missing tonight's entry.

---

### New Endpoints Added

| Method | Path | Purpose |
|---|---|---|
| POST | `/bedtime-log` | Save/update tonight's bedtime state (upsert) |
| GET | `/bedtime-log/latest/{userId}` | Retrieve most recent bedtime log |

---

### Concept Summary — Session 10

| Concept | One-line summary |
|---|---|
| Upsert pattern | `findOrCreate` then `save` — JPA uses presence of `id` to decide INSERT vs UPDATE |
| `@UniqueConstraint` | Enforces one row per (user, date) combination at database level |
| Java records | Concise immutable data containers — equivalent to class with final fields + auto-generated methods |
| Effectively-final rule | Lambda variables must not be reassigned; use object setters to mutate state inside lambdas |
| Personalised prediction | Pair bedtime BGs with next-morning data over time — prediction accuracy grows with each night logged |
| Context injection | Precompute and format data into a string, then append to AI prompt — AI reasons over it as text |
| Three system prompts | Separate role + format per context (PRE/POST meal, BEDTIME) prevents confused, generic responses |
| Clinical-to-personal transition | Day 1: AI uses published T1D guidelines; Day N: AI uses user's own historical data pattern |

---

## Session 11 — DAYIBEN Voice Assistant Redesign

### What We Changed and Why

The original voice assistant had one problem: it was a robot. It asked the same fixed set of questions every time, in the same order, whether the user wanted to log glucose or get AI advice. Users had no choice in what to do.

The new version — named **DAYIBEN** — works like JARVIS from Iron Man: it asks "what do you want to do?" first, then walks through only the questions relevant to that task.

---

### 1. The "Intent First" Architecture

**Before:** Fixed linear flow — always asked night log, then glucose, then meal, then AI advice. Every. Single. Time.

**After:** Menu-driven multi-flow state machine.

```
Boot → Identify user → MAIN MENU → detect intent → run that flow → offer more help → MENU
```

Six flows available from the menu:
| Say... | Triggers |
|---|---|
| "log my morning check-in" | NIGHT flow — 7 questions → save `/night-log` |
| "log a glucose reading" | GLUCOSE flow — 4 questions → save `/glucose-readings` |
| "log a meal" | MEAL flow — 5 questions → save `/meals` |
| "get AI advice" | AI flow — 4 questions → call `/ai-suggest` → read advice aloud |
| "log an insulin dose" | INSULIN flow — 3 questions → save `/insulin-doses` |
| "bedtime check" | BEDTIME flow — 3 questions → save `/bedtime-log` → call `/ai-suggest` |

**Why this matters:** A user who only wants to log glucose doesn't need to sit through night log questions. The right conversation for the right task = much less friction.

---

### 2. The State Machine

The voice assistant is built around a state object `S` and a step runner function.

```js
const S = {
  phase: 'BOOT',     // BOOT | IDENTIFY | MENU
  flow: null,        // NIGHT | GLUCOSE | MEAL | AI | INSULIN | BEDTIME
  step: 0,
  retries: 0,
  userId: null,
  userName: null,
  data: {},          // collected answers for the current flow
};
```

**Step runner logic:**
```js
async function runStep() {
  const step = currentSteps[stepIdx];
  if (step.skip_if && step.skip_if(S.data)) { stepIdx++; runStep(); return; }
  if (step.action) { await ACTIONS[step.action](); return; }
  await speak(step.ask(S.userName, S.data));
  listen(handleAnswer);
}
```

Each step is an object with: `ask(name, data)`, `parse()`, `optional`, `skip_if(data)`, and optionally `action`. This is the **table-driven state machine** pattern — behaviour is in data, not nested if/else chains.

**Why `skip_if`?** Conditional questions. "What was the lowest value?" should only be asked if the user said YES to "did you have a night low?" The `skip_if: d => !d.hadNightLow` handles this cleanly without branching the step array.

---

### 3. Universal Command Handling

Every answer is checked for global commands BEFORE being parsed:

```js
if (/^(cancel|stop|never mind)/.test(tl))      → return to menu
if (/^(repeat|again|say that again)/.test(tl)) → re-speak question, re-listen
if (/^(help|what can i say)/.test(tl))         → speak options, re-listen
if (step.optional && /^(skip|pass|next)/)       → skip field, advance
```

**Why global commands?** Robustness. The user might mispronounce a number, change their mind mid-flow, or forget what was asked. These escape hatches prevent the user getting "stuck."

**Why check BEFORE parsing?** If you parsed first, "repeat" might accidentally be interpreted as a number (it's not, but edge cases). Command check comes first, always.

---

### 4. Retry Logic

If the parser returns `null` (unrecognised answer), the assistant retries up to 3 times before giving up:

```
Attempt 1: "I did not quite get that. Could you say it again?"
Attempt 2: "Apologies — still not clear. Try again, please."
Attempt 3 (optional field) → skip silently
Attempt 3 (required field) → reset retries, rephrase question
```

**Why a retry limit?** Without one, the assistant can get stuck forever on a bad microphone or strong accent. Skipping optional fields after 3 failures keeps the flow moving.

---

### 5. Intent Detection

The menu uses keyword regex matching to detect what the user wants:

```js
const INTENTS = [
  { flow: 'NIGHT',   rx: /morning|night log|woke up|check.?in/i },
  { flow: 'GLUCOSE', rx: /glucose|blood.?sugar|reading|mmol/i   },
  { flow: 'MEAL',    rx: /meal|food|ate|eating|breakfast|lunch|dinner/i },
  { flow: 'AI',      rx: /advice|suggest|help|what should/i },
  { flow: 'INSULIN', rx: /insulin|injection|dose|units/i },
  { flow: 'BEDTIME', rx: /sleep|bed|bedtime|about to sleep/i },
];
```

**Why regex over exact matching?** Users don't say "log glucose reading." They say "my sugar is 8" or "I want to check my blood sugar." Regex catches natural variations without needing NLP.

---

### 6. JARVIS / DAYIBEN Personality

Key traits:
- **Formal but warm**: "Of course, Yash." not "OK!"
- **Descriptive of actions**: "Connecting to the analysis module." / "Saving your overnight data."
- **Uses user's first name** at key moments (greeting, bedtime, farewell) — not every line (that becomes annoying)
- **Contextual confirmations**: only confirms numbers that matter ("8.2 millimoles noted.") — doesn't confirm everything
- **Time-aware greeting**: "Good morning / Good afternoon / Good evening" based on current hour
- **JARVIS farewell**: "DAYIBEN signing off. Take care, Yash."

---

### 7. Visual Design — JARVIS HUD

The UI was completely redesigned with:

- **Dark background** `#020c18` — near-black deep blue
- **Scanline overlay** — subtle CRT-style lines via a repeating-linear-gradient pseudo-element
- **Background grid** — faint 40px grid lines give a technical "holographic" feel
- **Three rotating rings** — outer (22s), middle (16s counter-clockwise), inner (11s) — each with a glowing node marker
- **Central core** — 90px circle that breathes/pulses with different animations per state
- **Audio visualizer** — 10 bars with staggered animation delays simulate a waveform

**State → visual mapping:**
| State | Ring colour | Core animation | Bars |
|---|---|---|---|
| Standby | Dim blue 25% | Slow breathe | Hidden |
| Listening | Bright cyan, rings speed up 3×  | Pulse in/out 1.2s | Active cyan |
| Speaking | Green | Slow wave | Active green |
| Processing | Amber, rings speed up 5× | Fast flicker | Active amber |

**Why CSS-only animations?** No canvas, no JavaScript loops. CSS `@keyframes` + `animation-duration` changes via class switching. This means the animations are GPU-accelerated and won't block the JavaScript thread (which is busy with speech recognition and API calls).

**Ripple effect on actions:** When a save or AI call completes, a `ripple-ring` div is injected into `#hud-wrap` and animates outward, then self-removes after 2.1 seconds. Pure CSS animation, no JS needed after injection.

---

### 8. Data Panel + Transcript

**Left panel (Session Data):** Fills in as the user answers questions. Each answered field appears as a row with label + value. Cleared between flows so it always shows the current task's data only.

**Right panel (Transcript):** Colour-coded log of everything said:
- Blue border → DAYIBEN speaking
- White border → User's words (from speech recognition)
- Italic/grey → System events ("Saving...", "Flow: GLUCOSE")
- Green → Success confirmations
- Red → Errors

**Why separate panels?** The user needs to see both: "what did I say?" (transcript) and "what has been collected so far?" (data panel). A combined log would make it hard to distinguish.

---

### Concept Summary — Session 11

| Concept | One-line summary |
|---|---|
| Intent-first architecture | Ask what to do before asking how — much less friction than a fixed flow |
| Table-driven state machine | Flow steps as data objects, not if/else branches — easy to add new flows |
| `skip_if` | Conditional questions without branching the step array |
| Global command layer | Check for cancel/repeat/help before parsing any answer |
| Retry with escalation | Try 3 times, then skip optional or rephrase required fields — prevents infinite loops |
| Regex intent detection | Natural language is too varied for exact match — regex catches speech patterns |
| CSS-only animations | GPU-accelerated, zero JS overhead — state driven by class names on `#hud-wrap` |
| Ripple on action | Self-removing DOM element + pure CSS animation = no cleanup code needed |

---

## Session 14 — UI Overhaul: Dashboard, Advice Cards, Success Cards, Conditional Fields

### The Problem We Solved

The app was functional but felt raw — every successful form submission printed JSON, AI advice was a wall of plain text, and users had to know what each field meant from context alone. The complaint: "lots of data to enter and less information or basic I am getting."

Three specific pain points:
1. Raw JSON responses after logging glucose / meals / insulin — unreadable for non-developers
2. AI advice as plain text — a block of `CARB TARGET: 45g — reason` with no visual hierarchy
3. `step="1"` on glucose inputs — couldn't enter decimal readings like 7.2 mmol/L
4. Night log always showed "Lowest Reading" and "Highest Reading" fields even when the user said No night low/high

---

### 1. Dashboard Tab — Live Status Overview

**New files:**
- `dto/DashboardResponseDto.java` — fields: glucose (value, status, tag, minutesAgo), insulin (units, type, minutesAgo), meal (name, type, carbs, minutesAgo), hypoRisk (score, level, factors, prediction), nightLogDone, wakeUpGlucose
- `service/DashboardService.java` — queries all 5 repositories, calls `hypoRiskService.calculate()`, calls `nightLogService.getTodaysLog()`
- `GET /dashboard/{userId}` endpoint added to `AppController.java`

**What the frontend shows (`app.js` — `loadDashboard()`):**

A 2×2 stat card grid:
- **Current Glucose** — value coloured by status (red=LOW, green=NORMAL, amber=HIGH), status badge, tag + minutes ago
- **Last Insulin** — units, type, minutes ago
- **Last Meal** — meal name, carbs, minutes ago  
- **Hypo Risk** — score/100, coloured level badge, prediction alert if trending down, risk factor list

Plus a night-status bar at the top: green "Morning check-in done — Wake-up glucose: 7.2 mmol/L" or amber "Morning check-in not done yet".

The dashboard auto-loads when you click the tab. A manual "Refresh" button forces a re-fetch.

**Why `Duration.between(readingTime, LocalDateTime.now()).toMinutes()`?**
`Duration.between` computes the exact gap between two `LocalDateTime` values. `.toMinutes()` converts it to a whole number of minutes. This gives "47m ago" instead of a timestamp, which is far more useful at a glance.

---

### 2. AI Advice Cards — Structured Visual Output

**The problem:** The AI output was a block of structured text like:
```
CARB TARGET: 45g — glucose at 7.2, moderate risk
PROTEIN TARGET: 25g — 72kg body weight, MODERATELY_ACTIVE
```
Displaying this with `<pre>` gives a monospaced block. No visual hierarchy.

**What we built (in `app.js`):**

`parseAdviceCards()` splits each line on `: ` (key/value) then on ` — ` (value/reason).

`ADVICE_META` maps each key to an icon and colour theme:
- `CARB TARGET` → 🍞, blue card
- `PROTEIN TARGET` → 🥩, purple card
- `NUTRITION TIP` → 💡, amber card
- `EXERCISE NOTE` / `EXERCISE WINDOW` → 🏃/⏰, teal card
- `PATTERN ALERT` → 📊, gray card
- `SLEEP SAFETY` → 🛡️, **dynamic** (green if SAFE, yellow if BORDERLINE, red if RISKY)
- `NIGHT LOW RISK` → ⚠️, **dynamic** (green=LOW, yellow=MODERATE, red=HIGH)
- `MORNING OUTLOOK` → 🌅, blue card

**Dynamic colour logic:** For keys where the colour depends on the safety level (SLEEP SAFETY, BEDTIME SNACK, NIGHT LOW RISK), `getAdviceMeta()` reads the value text and maps it:
```
SAFE / LOW / "No snack needed"     → green card (ac-green)
BORDERLINE / MODERATE / "Snack recommended" → yellow (ac-yellow)
RISKY / HIGH / "Snack required"    → red (ac-red)
```

The AI's structured output format (forced by the system prompt) becomes a visual card layout in the frontend. The system prompt engineering from earlier sessions pays off here — because the AI always outputs a consistent format, the parser is reliable.

**CSS classes added:** `.advice-cards`, `.advice-card`, `.advice-card-icon`, `.advice-card-body`, `.advice-card-key`, `.advice-card-value`, `.advice-card-reason`, plus colour theme classes `.ac-blue`, `.ac-purple`, `.ac-amber`, `.ac-teal`, `.ac-indigo`, `.ac-gray`, `.ac-green`, `.ac-yellow`, `.ac-red`.

The `<pre>` elements in `index.html` were replaced with `<div id="ai-advice-cards">` and `<div id="bt-advice-cards">`. `renderAdviceCards(containerEl, text)` writes the card HTML into these divs.

---

### 3. Success Cards — Replacing Raw JSON

**The problem:** `showJson(elId, result)` dumped the full API response as formatted JSON after every form submission. For a developer this is useful; for a user trying to confirm "did my glucose reading save?" it's noise.

**What we built:**

`showSuccess(elId, title, fields)` — writes a green card with a title and key-value pairs:
```
✓ Glucose reading saved
Value: 7.2 mmol/L   Status: NORMAL   Tag: PRE MEAL
```

`showError(elId, result)` — shows just the `message` or `error` field from the JSON, not the full object.

**Where applied:**
- `logGlucose()` — shows value, status, tag
- `logInsulin()` — shows units, type
- `logMeal()` — shows meal name, type, carbs, protein
- `submitNightLog()` — shows wake-up glucose, night low, night high

Fetch operations (`getUser`, `getPreferences`) keep using `showJson` — they're intentionally showing full data for confirmation.

**CSS added:** `.success-card`, `.success-card.visible`, `.success-card-title`, `.success-card-fields`, `.success-card-field`. The element starts with `display:none` (via `.success-card`) and shows when `.visible` is added.

Note: the `response` div class was changed to `success-card` in the HTML for form-submission elements. This is a new class, not the old `.response.success`. The old `.response` class (with monospace font) is no longer used for success cases — only for error cases and JSON fetch results.

---

### 4. Conditional Night Log Fields

**The problem:** "LOWEST READING" and "HIGHEST READING" were always visible, even when the user selected "No" for night low/high. This made the form confusing — why fill in a lowest reading if you didn't have a low?

**The fix:**

`index.html` — the label wrappers got IDs and default `display:none`:
```html
<select id="nl-hadLow" onchange="toggleNightField('nl-lowGroup', this.value === 'true')">
<label id="nl-lowGroup" style="display:none">LOWEST READING...</label>
```

`app.js` — one shared toggle function:
```javascript
function toggleNightField(groupId, show) {
    const el = document.getElementById(groupId);
    if (el) el.style.display = show ? 'flex' : 'none';
}
```

**Why CSS Grid handles hidden labels gracefully:**
When `display:none` is set on a grid item, it is completely removed from the grid flow — no gap is left. The adjacent items shift to fill the space. This is different from `visibility:hidden` which hides the element but preserves its space.

---

### 5. Glucose Input Step Fix

All glucose inputs were `step="1"`, making them increment in whole numbers only. Glucometers report to one decimal place (7.2, 8.4, 3.6). Changed to `step="0.1"`:
- `nl-wakeup` (wake-up glucose in night log)
- `nl-lowVal`, `nl-highVal` (night low/high readings)
- `g-value` (main glucose reading input)
- `bt-glucose` (bedtime glucose input)

Placeholder values also updated to show decimals: `7` → `7.2`, `3` → `3.2`, `14` → `14.0`, `8` → `8.0`.

---

### Summary of Files Changed

| File | Change |
|------|--------|
| `dto/DashboardResponseDto.java` | **NEW** — dashboard aggregate DTO |
| `service/DashboardService.java` | **NEW** — queries all data sources, calls hypo risk |
| `controller/AppController.java` | Added `DashboardService` injection + `GET /dashboard/{userId}` |
| `static/index.html` | Dashboard tab, step="0.1" fixes, conditional night log fields, advice card divs |
| `static/style.css` | Dashboard grid, stat cards, advice cards, success cards, responsive updates |
| `static/app.js` | `loadDashboard()`, `renderAdviceCards()`, `showSuccess()`, `showError()`, `toggleNightField()`, updated all form handlers |

---

### Concepts Learned This Session

| Concept | One-line summary |
|---|---|
| `Duration.between().toMinutes()` | Compute time gap between two `LocalDateTime` values as integer minutes |
| Parser-friendly structured output | System prompt forces a consistent format → frontend parser is reliable |
| Dynamic colour from value text | No extra backend field needed — parse the first word of the value to pick the colour |
| `display:none` on grid items | Grid completely removes the item; adjacent items shift — unlike `visibility:hidden` |
| Success vs error card separation | Success cards show clean fields; error cards show the message; JSON for fetch/debug only |
| `step="0.1"` on number inputs | Browser restricts to one decimal by default — matches real glucometer readings |
