-- GnomMusic: таблица для хранения метаданных медиатеки (плейлисты, лайки, названия, настройки — без MP3)
create table if not exists public.user_backups (
  user_id uuid primary key references auth.users (id) on delete cascade,
  payload jsonb not null,
  track_count integer not null default 0,
  playlist_count integer not null default 0,
  updated_at timestamptz not null default now(),
  constraint user_backups_payload_size check (octet_length(payload::text) <= 5242880)
);

-- Явно настраиваем права для Data API: анонимам доступ запрещён, только authenticated
revoke all on table public.user_backups from public, anon;
grant select, insert, update, delete on table public.user_backups to authenticated;

-- Включаем Row Level Security (каждый пользователь видит и меняет только свою строку)
alter table public.user_backups enable row level security;

drop policy if exists "user_backups_select_own" on public.user_backups;
create policy "user_backups_select_own"
  on public.user_backups
  for select
  to authenticated
  using ((select auth.uid()) = user_id);

drop policy if exists "user_backups_insert_own" on public.user_backups;
create policy "user_backups_insert_own"
  on public.user_backups
  for insert
  to authenticated
  with check ((select auth.uid()) = user_id);

drop policy if exists "user_backups_update_own" on public.user_backups;
create policy "user_backups_update_own"
  on public.user_backups
  for update
  to authenticated
  using ((select auth.uid()) = user_id)
  with check ((select auth.uid()) = user_id);

drop policy if exists "user_backups_delete_own" on public.user_backups;
create policy "user_backups_delete_own"
  on public.user_backups
  for delete
  to authenticated
  using ((select auth.uid()) = user_id);
