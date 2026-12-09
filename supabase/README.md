# Supabase setup — Weight Loss Group Challenge

No live project exists yet. When Matt creates one, apply the migrations in
order and copy two values into the clients. Nothing in this repo talks to a
real project until then.

## 1. Create the project (Matt, in the browser)

1. https://supabase.com/dashboard → New project.
2. Any name (e.g. `quantified-fat-loss`), any region close to home
   (US West is fine), set a database password and keep it somewhere safe.
3. Free plan — no card required.

## 2. Apply the migrations

Supabase dashboard → SQL Editor → New query, then paste each file in order
and Run:

1. `migrations/001_schema.sql` — tables, profile trigger, invite codes,
   setting locks.
2. `migrations/002_rls.sql` — Row Level Security policies.
3. `migrations/003_views.sql` — leaderboard + status views, join-by-code RPC.

Or with the Supabase CLI (from this directory, once logged in):

```sh
supabase link --project-ref <ref>
supabase db push
```

## 3. Copy the two values the clients need

Project Settings → API:

- **Project URL** → `SUPABASE_URL` (Android) / `VITE_SUPABASE_URL` (web)
- **anon public key** → `SUPABASE_ANON_KEY` / `VITE_SUPABASE_ANON_KEY`

The **anon** key is safe to ship in the apps — all data access is gated by
Row Level Security. Never put the **service_role** key in a client.

## 4. Auth settings to check

Authentication → Sign-in providers → Email: enabled. Confirm-email can stay
on (users get a confirmation link) — the clients handle the "check your
email" state.

## 5. Ongoing notes (from the plan)

- Free projects pause after 7 days idle. Poke it weekly between setup and
  Jan 1 (any login wakes it).
- No automatic backups on Free. Export the DB before Jan 1 and weekly
  during the challenge.
- No Storage bucket is used in v1 (no photos/video in the app).
