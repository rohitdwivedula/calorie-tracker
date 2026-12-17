# Batch Nutrition — Android V1

Local-first batch nutrition tracking for a personal ARM64 Android phone (Android 8+).
Create foods, add ingredient quantities to a named dish, then tap **Finished** when
it is gone. No cooked weight, meal categories, pre-portioned containers, account, OCR, or backend.

## Compose UI

The application UI is Kotlin Jetpack Compose with Material 3: shared dark color
scheme, typography, component shapes, scaffold, navigation bar, cards, fields,
sliders, chips, dialogs and date/time controls. The XML theme configures only the
host window. CameraX PreviewView uses AndroidView interop; camera actions are Compose.
The old Java widget activity has been removed.
Rendered test previews are in [docs/screenshots](docs/screenshots/README.md).

`TrackerViewModel` keeps navigation and active form state in SavedStateHandle.
Cooking drafts are also autosaved to SQLite after each name/ingredient change,
so **Today → Drafts** can resume them after Back, app closure or process death.
Multiple drafts are supported; discarding requires confirmation. Drafts do not
contribute to intake or available dishes. **Done cooking** saves the batch and
removes its draft in one transaction. Edits remain separate from saved batches
until confirmed.
Screens and shared components are split under `ui/`. `TrackerRepository` contains
the existing Java accounting/persistence queries, `FoodLookup` handles explicit
archived API lookup, and `BatchOperations` edits recorded facts without UI code.
Database schema 5 adds a local weight cache. Backup schemas 1–6 remain supported. Returning to the app refreshes the as-of calculations.

Model attribution for AI-assisted commits is required by [AGENTS.md](AGENTS.md).
Release publication always requires user approval. Personal backups and nutrition
audits must never be release assets; use the [private file handoff](docs/private-downloads.md) managed outside this repository.
[FatSecret networking](docs/fatsecret-networking.md) explains static outbound-IP options.

## App icon

A smiling rice-bowl mascot is packaged as an adaptive launcher icon with Android
13+ monochrome/themed support. The full-color art was generated with built-in
imagegen and is bundled locally; no image requests happen at runtime. Source,
prompt and rendered preview are documented in [docs/icon](docs/icon/README.md).

## Current interface

The app uses a dark theme throughout. Today shows calories, protein and fiber;
History and Stats are directly accessible. Unknown nutrients display as — and
partial known totals as ≥, rather than implying missing nutrition is zero.

**Import foods (JSONL)** opens from Quick log, Add ingredient, or Foods. Paste one food
object per line and review the weighed portions together. Quick log records separate
food entries at the same time. Cooking appends separate ingredients to the current
draft, and Foods saves library entries. A single existing label JSON also works.
The optional `portionQuantity` uses the basis unit and defaults to the basis quantity.
Use `estimatedNutrition: true` for estimated macros. Copy prompt supplies a complete
example, and Enter food manually opens the nutrition form.

Add ingredient opens the camera immediately, with saved foods and food import
fallbacks. Done cooking saves the dish. The portion slider covers 1–8 servings in
quarter-serving steps; type quantities above 8 or below 1 when needed.

History combines logged dish portions, quick foods and calorie-only entries into a
newest-first timeline. Each tile has a date group, 24-hour time, name, dish share
where applicable, calories, protein and fiber. Scrolling loads more rows in batches
of 25 with Compose LazyColumn. Models are built in memory from database records;
the UI is paginated rather than issuing a separate SQL query for each page.
Legacy batch completion summaries are labeled as estimates, not invented meals.

Stats opens on **Energy**, with period balances and daily averages over logged days.
In **Nutrients**, the day view shows calories, macros, vitamins and minerals for the selected date.
Longer ranges show daily averages and reference coverage across logged days in that period. Zero-calorie foods count as logged
days; saved foods/cooking do not. Averages divide known nutrient amounts by all logged days. Partial averages show ≥ and entirely unknown values show —.

Choose **Settings → Nutrient references** once
for automatic US adult (19+) age/sex-specific RDA/AI targets. Enter birth month/year
as MM/YYYY; age and reference bands update automatically at the start of the birth
month. No birth day is stored. Legacy age-only profiles stay readable until updated. Optional pregnancy/lactation
rows cover ages 19–50. No demographics are assumed. Existing custom targets override
references and can be reset individually to the profile value. Sodium uses a CDRR
threshold/limit rather than an adequacy goal, and total fat shows an energy range rather
than a made-up gram RDA. Reference targets are not safety upper limits. All history
compares with the current profile; changing references does not change food/expenditure
facts. The profile is included and validated in schema 4 backups, without a SQL migration.
Reference values, units, scope and official sources are documented in
[docs/nutrient-references.md](docs/nutrient-references.md).

The shared picker offers Day, Week (Sunday–Saturday by default), Month, 8 wk, and Year. Browse with arrows, jump using the
range/date picker, or scroll the wider charts. Tap a bar to select its period and
use View food log to inspect its entries. Toggle intake/deficit; surplus bars extend
below zero. Coverage always shows logged days versus calendar days in the range.
Averages and intake/expenditure/balance totals include only logged days. Today's
expenditure accrues through the same as-of instant; historical days use their effective
expenditure rates and full local calendar days, including daylight-saving transitions.
Empty days do not generate a deficit. The full-week target is separate.
`LoggedHistory` is a rebuildable calculation over the existing authoritative records;
no stored inferred history is needed. Legacy linear allocations can
contribute on eligible dates and are labeled when present; they never establish
new logged dates by themselves.

Tapping a dish portion in History opens its ingredient contributions, scaled to
that recorded percentage, with a Whole dish toggle. Calories, protein, fiber and
ingredient quantities use the saved snapshots. Edit portion remains a separate action.

Lookup and manual entry now support optional fiber, vitamins A/C/D/E/K/B1/B2/B3/
B6/B9/B12 and calcium, iron, magnesium, potassium, zinc, selenium and sodium.
Mass values are stored in grams and converted to g/mg/µg for display and goal entry.
Open Food Facts [_100g/_serving fields](https://github.com/openfoodfacts/openfoodfacts-server/blob/main/html/data-fields.txt)
use normalized mass values. Missing nutrients stay absent. Goals are stored with
settings and included in backups. Old snapshots remain unchanged when saved food
nutrition is updated; rescan to obtain optional values for future ingredients.

Manual entry validates each field before saving. Calories are required. Enter `0` for a printed
zero and leave unlisted nutrients blank. Under **Serving size, vitamins & minerals**, tap **% DV** beside a
vitamin/mineral to enter a US label percentage. Choose Current US or Older US;
the original percentage and reference are retained in foods, snapshots and backups.
These label references are separate from personal RDA/AI targets. Unresolved older
vitamin A/E/folate forms retain the percentage without inventing a nutrient amount.
See [label references and conversions](docs/label-daily-values.md).

In the manual editor, tap **JSON → Paste JSON → Fill form**, review and save.
If your AI chat needs the label format, tap **Copy prompt**. This app
does not send photos or call an LLM. Imports replace nutrition fields in the form;
unknown values remain blank and required fields still need explicit input.
See the [label JSON format](docs/label-json.md).

Quick log and ingredient cameras include **Flip camera** at the preview's top
right and **Choose barcode image** at its bottom right. Gallery selection uses
Android's image picker without broad photo/storage permission, and also works
when camera permission is denied. Selected images are scanned locally for food
barcodes/product QR codes using the same lookup flow; photos are not saved by the
app. Cancelling or unreadable images leave manual entry available. Camera flip
requires both front and rear cameras; flash is enabled only on a supported camera.

Barcode-based lookups show a centered, editable barcode chip above the result,
including loading, missing nutrition and successful portion screens. Tap it to
correct the prefilled number and look up again. Leading zeros are preserved;
invalid lengths are flagged without changing the current result. A new lookup
resets the pending portion amount but preserves the cooking draft and existing
food/history records. Manual and generic foods without a barcode have no chip.

Quick log and Add ingredient use the same camera activity and expose the same
actions: scan/gallery, search, manual food, manual barcode and Add calories. Only
the destination changes. Quick log saves intake; Add ingredient changes the dish
draft. Both reuse the food editor, portion screen and lookup providers. Camera
launching also uses one shared path.

**Add calories** within a dish creates an editable/removable calories-only
ingredient snapshot (for example, a seasoning estimate). Its macros/nutrients are
absent, not zero. It is not saved as an immediate intake log or a library food.
The calories follow the dish's existing portion/allocation policy, including the
8% digestion fallback on the allocated calories. Changing the estimate updates
future calculations; duplication and backup/restore preserve the snapshot.
Existing databases/backups remain supported without a schema migration. Backups
containing these new snapshots require an app version that understands them.

Entering Search foods starts a fresh query, filter and list position, including
return navigation. Rotation/activity recreation preserves typing in progress.
Saved foods remain available offline; only the transient search state resets.
History tiles and direct-food details show consumed amounts from ingredient
snapshots, such as `2 servings · 120 g`. Serving equivalents require an explicit
saved grams/mL conversion; nutrition basis or calories never imply a serving size.
Corrected consumed shares scale the displayed amount, and later library edits
do not change historical quantities. Dish events continue to show percent eaten.

Protein, fiber, carbs and fat are visible together in cooking totals/ingredient
tiles, Today, food/dish details and contributions, History, food search results
and balance summaries. These use a shared `MacroSummary` component with compact
wrapping rows for lists and a two-column grid for totals. Existing portion entry,
manual food entry and Stats already expose all four. Missing values show `—`;
partially known totals retain the `≥` minimum marker. Cooking uses the whole dish,
while logged food and dish portions show the consumed share. Calories-only logs
continue to identify their macros as unknown. Calculation/storage are unchanged.

## Expenditure

Today compares expenditure accrued so far with intake recorded so far. Resting
metabolic rate starts at **1,766 kcal/day** and is editable with an effective date.
Resting accrues by elapsed fraction of the local calendar day (including 23/25-hour
DST days). Previous dates keep their effective resting rate. Digestion, steps and
extra activity are added as recorded; this is not a full-day forecast.

Expand **Spent so far** on Today for Resting / Food digestion / Steps / Extra activity.
**Daily details & activity**, **Settings → Steps & activity**, or a selected daily chart
bar opens the dated detail screen. Add activity calories with a date, additional kcal
and optional description; multiple entries can be edited or deleted. These are only
calories above resting and beyond movement already counted through steps.

Digestion uses the existing per-day macro allocations without reducing food calories:
`protein × 4 × 0.25 + carbs × 4 × 0.075 + fat × 9 × 0.02`.
These fixed coefficients are approximations within the ranges discussed by
[Westerterp (2004)](https://pmc.ncbi.nlm.nih.gov/articles/PMC524030/), not individual
measurements. They live in `ExpenditureCoefficients.java`, together with the requested
30 kcal per 1,000 steps and a user-chosen 8% digestion fallback for calorie-only logs;
none are configurable in Settings. A 1,100 kcal quick log adds 88 kcal of estimated
digestion. The fallback applies only to that entry instead of macro-based TEF, never
on top of it or to the whole day's calories. Its protein/carbs/fat remain unknown in
nutrition summaries. Foods receive digestion credit for the macros supplied. If their
combined 4/4/9 energy exceeds the printed calories by more than the greater of
10 kcal or 20% on the same basis, the app retries with reported fiber excluded from
carbohydrate energy. If that resolves the excess, the digestion estimate uses the
remaining carbs. Otherwise the app flags the food and skips its digestion estimate. Any unresolved missing macros
outside calorie-only entries still leave digestion incomplete. The breakdown labels
the fallback explicitly. Changing, backdating or deleting a quick log recalculates
only its day's fallback; food calories are never changed.

Stats opens on the current week and keeps the selected date and range across all three tabs.
The Weight chart shows individual weigh-ins in day, week, and month views. The eight-week
and year views give each measured day equal weight. Tap a chart point to inspect its readings.
The Weight tab requests READ_WEIGHT separately and syncs on entry, resume, or refresh.
**Import past weigh-ins** accepts a JSON file or pasted readings in lb or kg, with optional local times, time zone, and body-fat percentages. Review the rows before saving. Same-day Health Connect overlaps start unchecked. Imported readings are local records included in backups.
**Refresh weigh-ins** rechecks the last 30 days, even after an empty first sync.
Automatic refresh uses incremental changes after the initial 30-day read. A Health Connect change token tracks new readings,
corrections and deletions. SQLite stores measurements and the token together. This
device cache is separate from food backups. No older-history permission is requested.

Scale change compares the first and last three measured days, weighting daily means equally.
With fewer than six measured days it uses the largest equal, non-overlapping groups possible.
The energy comparison sums logged balances between the groups’ mean dates (first inclusive,
last exclusive) and shows logged-day coverage. One food log in that interval suffices.
The approximate conversion is 7,700 kcal/kg. Individual weight responses vary.
[Energy conversion and its limits](https://pmc.ncbi.nlm.nih.gov/articles/PMC2376744/)

Steps use AndroidX Health Connect 1.1.0 with foreground READ_STEPS access;
no writes, raw-record sums, custom counter, active-energy import or background permission.
`aggregate(AggregateRequest(metrics = setOf(StepsRecord.COUNT_TOTAL), ...))` queries all
origins together, relying on Health Connect's priority-based deduplication as described
in the official [aggregate](https://developer.android.com/health-and-fitness/health-connect/aggregate-data)
and [read](https://developer.android.com/health-and-fitness/health-connect/read-data) guides.
Android 14+ uses the platform module; older supported phones may need Health Connect
installed. Samsung Health/watch data reaches the app only through Health Connect.

Launch/resume refreshes today and up to 30 recent dates since the new model began;
viewing a date and Refresh steps also requery that date. Queries cover the whole local
calendar day, including today, to match the daily Health Connect view. Only resting
expenditure is scaled by elapsed time; step totals are used directly. The observation
timestamp is still bounded to the check time. Existing clipped current-day caches
are marked stale until refreshed. Last checked means this app read Health Connect,
not that the upstream watch just synced.
Each local date/time-zone key
is replaced, not incremented. Cache entries retain the last successful count, sync time,
observed-through instant, query end and latest attempt/status. A successful measured zero is
separate from no data. Failure or revoked permission preserves saved inputs while
marking estimates incomplete/stale. A previous day's partial sync stays incomplete
until a read covers the whole day. Food logging works without Health Connect.

SQLite v3→v4 adds a separate step cache. On first use, a recorded model-start date and
new resting-rate input are added transactionally. Old total-expenditure `rate` records
are preserved; dates before the boundary retain their old accounting. No old total
rate is relabeled as resting. Portable backups include resting rates and extra activities
as authoritative records, plus a separate validated `cachedSteps` section to preserve
measured history across reinstalls and Health Connect's historical-read limits. Restored
step snapshots are flagged stale until refreshed; permissions/connection are rechecked.
No derived TEF or expenditure totals are stored. Old backups (schemas 1–3) still restore.

Weekly/cumulative balance and nutrient averages continue to count only days with food
intake logged. An activity-only day does not establish a logged food day. The full-week
deficit goal appears alongside weekly balances.

## Daily use

- Home shows three tiles: today’s estimated intake, today’s estimated deficit/surplus,
  and estimated weekly deficit/surplus from Sunday through now.
- Tap a home balance tile, the chart icon, or Energy balance in Stats for period
  charts, logged-day averages, food-log drill-down and selected-period balance. Charts
  default to Sunday weeks and honor the configurable week-start setting; the home
  weekly tile always starts Sunday.
- Set your own expenditure in **Settings (gear icon)**. Initial assumption is explicitly
  1,766 kcal/day resting. Set its effective date, tracking start, weekly deficit goal,
  week start and expected duration. Existing total-expenditure history remains separate.
- **Quick log** opens the camera. Scan a barcode, enter a barcode manually, or use
  **Add calories** for a calorie-only record (for example, 120 kcal). These records
  have unknown macros; the summary labels macro totals as incomplete when relevant.
  They can be edited/deleted in History. The When control opens date and 24-hour
  time pickers for both new and existing calorie-only logs. Backdating updates
  the same record and moves its intake to the chosen day without duplication;
  leaving the timestamp unchanged preserves its original instant. Saved foods are in the Foods tab. Scans use the source selection described below. Review
  the product's nutrition basis and save; incomplete nutrition requires manual entry.
  Product identity starts fresh on every lookup. Arbitrary QR URLs are never visited.
- Scanned foods open a nutrition-label page, preferring the package serving size and
  per-serving nutrient fields from Open Food Facts. Values are rounded for display;
  calculations retain their precision. Choose servings, grams or milliliters with a
  slider and editable quantity; selected calories/macros update live. The dark portion
  page puts controls first, with nutrition rows below;
  the confirmation action remains fixed at the bottom and Back returns to the previous screen. Grams/volume
  controls appear only with an explicit per-serving conversion. No ml-to-g assumption.
- Explicit g/ml amounts in serving-size text take precedence over structured unit
  metadata (which can conflict). Ambiguous fractions/decimal-comma text require a
  correction rather than a guessed conversion. A missing serving size falls back
  to the API's nutrition basis. Missing nutrients require correction, never zero.
- Edit nutrition / serving size is a secondary action. Corrections allow optional
  grams or ml per serving. Saved foods without serving metadata still work in their
  original units; rescan to retrieve current serving information. Existing batch
  snapshots are unaffected.
- Create a dish and tap Add ingredient: scan a barcode, enter a food manually, or choose
  a saved food. Save the food and enter its quantity to return to your dish. The dish
  name and ingredients are retained while scanning/adding foods. Availability defaults
  to the time you save; Change start time is an optional date/time picker.
  Each ingredient retains a complete nutrition snapshot.
  Tap an ingredient to correct its quantity without adding a duplicate.
- **Ate** asks for a share of the whole dish. A slider snaps to common amounts
  (10%, ¼, ⅓, ½, ⅔, ¾, and the remaining share); a percentage field accepts finer
  amounts. Nutrition for every ingredient is scaled together. Exact thirds remain
  exact internally even when displayed as 33.33%.
- **Finished** asks to log the remaining share at the current time. Earlier portions
  never change. If all of your share is already logged, it only marks completion.
- New dishes use explicit portions from creation: no intake accrues until a portion
  is recorded. Existing dishes retain their original linear accounting until Ate or
  Finished switches them to explicit portions, preserving old history until you act.
- Dish details let you correct/remove portions and timestamps. You cannot log beyond
  your share of the batch. Undoing completion removes its automatically logged
  remaining portion and reopens the batch. Duplication copies ingredients, not logs.
- Editing ingredients intentionally updates that batch's nutrition totals; edits to
  the saved food library never rewrite existing ingredient snapshots.
- For a packaged/simple food, choose **Log food now** in Foods and enter its quantity.
- Completed records remain in History. Saved foods and all accounting work offline.

## Raw lookup archive

Each successful Open Food Facts JSON lookup retains the complete decoded UTF-8 response text,
including fields the current app does not understand. A separate SQLite `lookups`
table stores a stable ID, requested barcode (as text, preserving leading zeros),
retrieval time, request URL, raw payload and SHA-256 checksum. Food records and
ingredient snapshots carry only `lookupId` references; they do not duplicate raw
payloads. Editable nutrition stays separate from the original provider response.
This is a source archive, not a cache of inferred intake or aggregates.

Backup schemas 3 and 4 include the archive and validates checksums, unique lookup IDs,
barcode/reference consistency and payload JSON before replacing data transactionally.
Older backups without archive references still restore. The raw response limit is
1 MiB per request and portable backup limit is 64 MiB; oversized data fails explicitly.
Only explicit product lookups access the network. Error pages/non-JSON HTTP errors
are not archived. JSON unknown-product responses from successful requests are kept.
No images are downloaded or saved; image URLs within API JSON remain plain text.

Responses retrieved during manual backup enrichment reflect their new retrieval
time, not the original scan. Historical ingredient quantities, corrections and
consumption records are preserved when missing nutrients are explicitly backfilled.
Future nutrient extraction can use archived fields without another API request.

## Accounting model

SQLite `nutrition.db` schema version 4 stores authoritative JSON documents in a
structured records table with stable IDs and explicit kinds: food, batch, direct,
draft, settings, effective-dated legacy/resting rates, and extra activity. Calorie-only
records store an instant and energy without fabricated nutrient values. Batch eating events carry stable IDs
and timestamps, and are included in backups. System Back navigates through prior screens, retaining in-memory inputs and scroll
position. Saving returns to the parent screen and clears intermediate entry screens;
only Back from home exits. Cooking drafts persist independently of activity recreation
and are included in exports.

SQLiteOpenHelper migrates older databases by adding the kind index, raw-lookup table and step cache without changing food facts;
unsupported future migrations fail rather than discarding data. The prototype's
separate `audit.db` is not imported or changed. No audit logs or images are collected.

Batch facts: ingredient quantities and nutrition snapshots, actual availability,
nullable actual completion, consumed-share ceiling, and recorded portions (stable ID,
actual timestamp, fraction of the whole batch, and whether Ate or Finished created
it). Direct food and calorie-only records are instantaneous. Explicit portions are
allocated once at their recorded times and never inferred or redistributed. Removing
all portions from an explicit batch leaves zero intake rather than reactivating a
linear estimate. Batch completion has no extra consumption charge beyond the
confirmed remaining-portion record.

The pure `RecordedPortions` calculator validates shares, computes remaining share,
and aggregates recorded amounts over half-open date ranges. `Estimator` retains
`linear-v1` for legacy batches and its duration setting. Completed legacy batches
allocate over their actual interval; unfinished legacy batches remain provisional.
No inferred consumption, meals, allocations, or aggregate caches are persisted.

Calendar views use epoch-millisecond facts and the device timezone, including DST.
Changing the device timezone changes calendar views, not recorded instants.

Resting expenditure accrues by elapsed fraction of the local calendar day, including
23/25-hour days. Effective-date rates preserve earlier assumptions. Nothing accrues
before tracking start. See Expenditure above for the component calculation and legacy
boundary. Current-week balance is only week-to-date, never an achieved full-week goal.

## Search foods by name

Quick log and Add ingredient cameras both offer **Search foods**; the Foods tab opens
the same screen. Type a name and press the search icon or keyboard Search. Saved foods
filter locally while typing; online queries are submitted explicitly rather than per
keystroke. Saved/OFF/FatSecret filters and source labels make each result identifiable.
FatSecret generic ingredients appear before its branded results. Preparation words
such as raw/cooked remain in the provider's name; no automatic substitution is made.

Tiles show the nutrition basis/serving description, explicit grams/ml when available,
calories, protein and fiber on that basis. Unknown values show a dash. More results
loads another page; failed pages can be retried without dropping previous results.
Slow/unavailable providers, missing keys and rate limits do not hide saved or successful
results from the other provider. Changed queries and revoked credentials reject stale
responses. Search previews remain in memory and never become food history by themselves.

OFF uses its dedicated `search.openfoodfacts.org/search` POST endpoint for text matching.
One exact-barcode batch lookup supplies current label nutrition for the page; missing
nutrition stays unknown if that request fails. Selecting an OFF result uses the normal
barcode detail/archive pipeline and explicitly selects OFF. FatSecret uses Premier
`foods/search/v6`, including standard servings and available nutrients. No photos are
requested or retained. Both selected results open the existing portion screen for direct
logging or dish ingredients. FatSecret food IDs allow later name-search selections to
reuse a saved food ID; recorded ingredient snapshots stay independent. A saved search
alias makes generic names easy to find offline under the original query.

Sources: [OFF search API](https://openfoodfacts.github.io/search-a-licious/users/ref-openapi/),
[OFF batch lookup](https://openfoodfacts.github.io/documentation/docs/Product-Opener/api/ref-cheatsheet/),
[FatSecret search](https://platform.fatsecret.com/docs/v6/foods.search).
No SQL or portable-backup schema migration is needed for name search.

## Barcode sources and device credentials

Quick log and dish ingredients share the portion screen's three source controls:
Saved (bookmark), OFF and FS. Scanning opens a saved food immediately, preserving
manual corrections. Both remote lookups run concurrently in the background; without
a saved food, OFF is the default and FatSecret is used if OFF is unavailable or lacks
required nutrition. Explicit source selection wins over late results. Old scans and
responses from removed/replaced credentials cannot change the current selection.

Switching sources preserves entered grams/ml when both foods have an explicit shared
conversion. Without one the portion resets with a notice; no grams=ml, scoop-size or
egg-weight assumptions are made. Neither prefetching nor switching changes saved
foods or old ingredient snapshots. Logging/saving an explicitly chosen source updates
the saved food for that barcode. Manual corrections become the Saved alternative,
leaving provider alternatives available for comparison. Missing nutrients stay absent.

**Settings → Food lookup → Connect FatSecret** accepts the user's Client ID and Client
Secret. The gray FS icon opens a setup prompt when credentials are absent. These
runtime values are never bundled in the APK, stored in SQLite, put in navigation/form
state, or included in exports. `FatSecretCredentials` encrypts them with an Android
Keystore AES/GCM key in `Context.noBackupFilesDir`, which Android excludes from cloud
backup and device transfer. Removing credentials deletes the file and invalidates the
in-memory token. Food restore leaves this device's credentials alone. Tokens are cached
in memory until shortly before expiry; responses to rate limits/access errors fail
gracefully without blocking saved foods or retry storms. FatSecret lookup results stay
in session memory; user-selected nutrition snapshots and provider IDs are saved normally.

The parser uses explicit g/ml serving sizes, converts micronutrient mg/µg to stored
grams, and keeps missing fields unknown. Ambiguous `oz` metrics are not interpreted
as mass or fluid volume. No automated API calls occur in the tests; synthetic providers
exercise concurrency, fallback, selection, editing and preservation of historical facts.

## Backup and privacy

**Settings → Export backup** writes a portable UTF-8 JSON file with backup schema 6
(restore also accepts schemas 1–5) and
authoritative records/settings using Android's document picker. **Restore** validates
types, quantities, dates, policy, IDs, snapshots and timestamps before a transactional
replacement. It replaces ALL tracker data after confirmation; it does not merge.
Repeated restoration cannot duplicate records. Export first to preserve current data.
Keep backups private: they contain food/activity history, saved step totals and settings. No signing keys or
personal backups belong in Git.

No analytics, photos or account registration for the tracker. Each explicit barcode
scan prefetches Open Food Facts and, if configured, FatSecret—even when the saved
food opens immediately. Explicit online searches send the search text to those providers.
These requests send only the requested barcode/query, not food history or backups.
FatSecret credentials are device-only and excluded from exports and Android backup. Open Food Facts community data is licensed
under ODbL; see https://world.openfoodfacts.org/data. Missing values never become zero.

## Build here

The ignored `.android-toolchain/` contains Temurin JDK 17, Android SDK platform 36,
build tools 35.0.0, command-line tools and Gradle's cache. Run:

```sh
./scripts/build-android.sh
# Other tasks:
./scripts/build-android.sh :app:lintDebug
```

Installable APK: `app/build/outputs/apk/release/app-release.apk`. Run
`./scripts/build-installable.sh` for the optimized APK, unit tests and release lint.
R8 strips unused code/resources; the release variant excludes debug preview tooling
and is non-debuggable. Personal sideload builds reuse the existing locally generated
debug signing identity, allowing an in-place update. No signing keys are committed.
For development, `./scripts/build-android.sh` still produces a normal debug APK at
`app/build/outputs/apk/debug/app-debug.apk`. Java 17, Kotlin 2.0.21, Gradle 8.11.1, AGP 8.10.1, Compose Material 3, CameraX,
bundled ML Kit barcode scanner. No OCR dependency.

For another Linux x86_64 machine, install a JDK 17 at `.android-toolchain/jdk` and
Google Android command-line tools at `.android-toolchain/sdk/cmdline-tools/latest`:

```sh
source scripts/android-env.sh
sdkmanager --sdk_root="$ANDROID_HOME" --licenses
sdkmanager --sdk_root="$ANDROID_HOME" 'platform-tools' 'platforms;android-36' 'build-tools;35.0.0'
printf 'sdk.dir=%s\n' "$ANDROID_HOME" > local.properties
./scripts/build-android.sh
```

Alternatively set Java/SDK paths normally and run `./gradlew :app:assembleDebug :app:testDebugUnitTest`.
Network access is required for initial dependency downloads. Android Studio is optional.

## Validation

The test suite includes pure accounting/barcode/nutrient tests, actual SQLite
upgrade and backup round-trip tests under Robolectric, and Compose interaction
tests for navigation, activity recreation, calorie logging, ingredient editing,
portion entry and completion. No network API calls are needed by these tests.

Compose previews are rendered through Robolectric's native graphics mode using
synthetic test data; they are not physical-device screenshots. Generated images
are under `app/build/outputs/compose-screenshots/`. The dialog flow uses a 320dp
profile because of Robolectric issue #8460; other screen checks use 411dp.

Camera hardware, permission UX on the Pixel and the system document picker still
need physical-device testing. Local build and APK validation results are recorded
in BUILD_REPORT.txt.
