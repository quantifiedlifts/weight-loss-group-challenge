# Weight Loss Group Challenge — project root

Week 1 build (Dec 8–14, 2026), per `../goals/fat-loss-group-app/files/v1-plan.md`.

## Layout

- `supabase/migrations/` — SQL to paste into the Supabase SQL editor, in order:
  `001_schema.sql`, `002_rls.sql`, `003_views.sql`. See `supabase/README.md`.
- `android/` — native Kotlin Android app, own fresh look for this app
  (NOT a QL/QE clone — Dec 8, 2026). Config in `local.properties`
  (see `android/local.properties.example`). Build: `android/build.sh` → debug APK.
- `web/` — Vite + TypeScript web app, own fresh look, PWA manifest + icons.
  Config in `.env` (see `web/.env.example`). Build: `npm install && npm run build`.

## Config (no live project yet)

Both clients read the Supabase URL + anon key from config — never hardcoded.
Until the project exists, both clients run against placeholders and show a
clear "Supabase not configured" state. See `supabase/README.md` for setup.

## Week 1 scope (done)

- Schema + RLS for all 9 tables, leaderboard/status views, join-by-code RPC.
- One profile, many groups: a user can be in multiple groups at once.
  Weigh-ins, measurements, pot, leaderboard are per group; profile is
  shared; starting weight is per group. No single-group assumption anywhere.
- Email auth: sign up / sign in / forgot password (both clients).
- Groups CRUD, invite codes, create-group settings form with the plan's
  defaults (weekly, % lost, next Jan 1, 90 days, $0 buy-in).
- Web PWA manifest + icons for Add to Home Screen.

## Still needs the live project

- Create the Supabase project and apply the migrations (see above).
- Fill in the real URL + anon key in both clients.
- Then: sign-up → create group → join by code, end to end on both clients.
