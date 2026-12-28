-- =============================================================================
-- UMBONI v2.3 — Dedicated Supabase PostgreSQL Schema & Strict RLS Policies
-- =============================================================================
-- Security rules:
--   1. NEVER embed the Supabase Service Role or Secret key inside any APK.
--   2. Configure ONLY Project URL (SUPABASE_URL) and Publishable/Anon Key
--      (SUPABASE_PUBLISHABLE_KEY) via AI Studio Secrets / CI secrets / .env.
--   3. All write permissions enforce Initiator-authoritative Flo-style rules:
--      - Initiator: full CRUD on advances & shared daily logs
--      - Receiver: strictly READ-ONLY on primary records
--      - Private notes: strictly owner-only
--      - Private chat: paired members only; immutable sender attribution
-- =============================================================================

create extension if not exists "pgcrypto";

-- Helper: updated_at trigger
create or replace function public.umboni_touch_updated_at()
returns trigger
language plpgsql
as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

-- 1. Profiles (owner-isolated; gender & theme never affect permissions)
create table if not exists public.umboni_profiles (
  user_id uuid primary key references auth.users(id) on delete cascade,
  display_name text not null check (char_length(display_name) between 1 and 60),
  gender text not null default 'PREFER_NOT_TO_SAY',
  role_preference text not null check (role_preference in ('INITIATOR', 'RECEIVER')),
  theme_preset text not null default 'NEUTRAL',
  color_palette text not null default 'FOREST_GREEN',
  theme_mode text not null default 'SYSTEM',
  font_scale numeric(3,2) not null default 1.00 check (font_scale between 0.85 and 1.35),
  discreet_notifications boolean not null default true,
  active_pair_id text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

drop trigger if exists trg_umboni_profiles_updated on public.umboni_profiles;
create trigger trg_umboni_profiles_updated
  before update on public.umboni_profiles
  for each row execute function public.umboni_touch_updated_at();

alter table public.umboni_profiles enable row level security;

drop policy if exists "profiles_owner_all" on public.umboni_profiles;
create policy "profiles_owner_all"
  on public.umboni_profiles
  for all
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

-- 2. Pairs (mutually approved; unilateral role swap strictly blocked)
create table if not exists public.umboni_pairs (
  pair_id text primary key,
  initiator_uid uuid not null references auth.users(id),
  receiver_uid uuid not null references auth.users(id),
  initiator_name text not null check (char_length(initiator_name) between 1 and 60),
  receiver_name text not null check (char_length(receiver_name) between 1 and 60),
  connection_method text not null check (
    connection_method in ('BLE', 'QR_CODE', 'LOCAL_HOTSPOT', 'WIFI_DIRECT', 'GOOGLE_SIGN_IN', 'INVITE_CODE', 'EMAIL_PAIRING')
  ),
  status text not null check (status in ('PENDING_APPROVAL', 'ACTIVE', 'DISCONNECTED', 'REVOKED')),
  approved_by_uids uuid[] not null default array[]::uuid[],
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint umboni_pairs_distinct_members check (initiator_uid <> receiver_uid),
  constraint umboni_pairs_active_mutual check (status <> 'ACTIVE' or array_length(approved_by_uids, 1) = 2)
);

create index if not exists idx_umboni_pairs_initiator on public.umboni_pairs(initiator_uid);
create index if not exists idx_umboni_pairs_receiver on public.umboni_pairs(receiver_uid);

drop trigger if exists trg_umboni_pairs_updated on public.umboni_pairs;
create trigger trg_umboni_pairs_updated
  before update on public.umboni_pairs
  for each row execute function public.umboni_touch_updated_at();

alter table public.umboni_pairs enable row level security;

drop policy if exists "pairs_member_select" on public.umboni_pairs;
create policy "pairs_member_select"
  on public.umboni_pairs
  for select
  using (auth.uid() = initiator_uid or auth.uid() = receiver_uid);

drop policy if exists "pairs_member_insert" on public.umboni_pairs;
create policy "pairs_member_insert"
  on public.umboni_pairs
  for insert
  with check (
    (auth.uid() = initiator_uid or auth.uid() = receiver_uid)
    and auth.uid() = any(approved_by_uids)
  );

drop policy if exists "pairs_member_update_status_only" on public.umboni_pairs;
create policy "pairs_member_update_status_only"
  on public.umboni_pairs
  for update
  using (auth.uid() = initiator_uid or auth.uid() = receiver_uid)
  with check (
    (auth.uid() = initiator_uid or auth.uid() = receiver_uid)
    -- Prevent unilateral role swap via standard update
    and initiator_uid = (select p.initiator_uid from public.umboni_pairs p where p.pair_id = umboni_pairs.pair_id)
    and receiver_uid = (select p.receiver_uid from public.umboni_pairs p where p.pair_id = umboni_pairs.pair_id)
  );

-- Helper functions for RLS role checks
create or replace function public.umboni_is_active_initiator(p_pair_id text)
returns boolean
language sql
stable
security definer
as $$
  select exists (
    select 1 from public.umboni_pairs p
    where p.pair_id = p_pair_id
      and p.status = 'ACTIVE'
      and p.initiator_uid = auth.uid()
  );
$$;

create or replace function public.umboni_is_pair_member(p_pair_id text)
returns boolean
language sql
stable
security definer
as $$
  select exists (
    select 1 from public.umboni_pairs p
    where p.pair_id = p_pair_id
      and (p.initiator_uid = auth.uid() or p.receiver_uid = auth.uid())
  );
$$;

-- 3. Temporary expiring pairing invites (1-hour TTL; Initiator creates, Receiver accepts/declines)
create table if not exists public.umboni_pair_invites (
  invite_code text primary key check (char_length(invite_code) between 4 and 32),
  creator_uid uuid not null references auth.users(id),
  creator_name text not null check (char_length(creator_name) between 1 and 60),
  creator_email text,
  target_email text,
  connection_method text not null check (
    connection_method in ('BLE', 'QR_CODE', 'LOCAL_HOTSPOT', 'WIFI_DIRECT', 'GOOGLE_SIGN_IN', 'INVITE_CODE', 'EMAIL_PAIRING')
  ),
  status text not null default 'OPEN' check (status in ('OPEN', 'ACCEPTED', 'DECLINED', 'CANCELLED')),
  responder_uid uuid references auth.users(id),
  pair_id text references public.umboni_pairs(pair_id),
  expires_at timestamptz not null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

drop trigger if exists trg_umboni_invites_updated on public.umboni_pair_invites;
create trigger trg_umboni_invites_updated
  before update on public.umboni_pair_invites
  for each row execute function public.umboni_touch_updated_at();

alter table public.umboni_pair_invites enable row level security;

drop policy if exists "invites_read_open_or_participant" on public.umboni_pair_invites;
create policy "invites_read_open_or_participant"
  on public.umboni_pair_invites
  for select
  using (
    auth.uid() = creator_uid
    or auth.uid() = responder_uid
    or (status = 'OPEN' and expires_at > now())
  );

drop policy if exists "invites_creator_insert" on public.umboni_pair_invites;
create policy "invites_creator_insert"
  on public.umboni_pair_invites
  for insert
  with check (
    auth.uid() = creator_uid
    and status = 'OPEN'
    and expires_at > now()
    and (connection_method <> 'EMAIL_PAIRING' or target_email is not null)
  );

drop policy if exists "invites_respond_or_cancel" on public.umboni_pair_invites;
create policy "invites_respond_or_cancel"
  on public.umboni_pair_invites
  for update
  using (
    status = 'OPEN'
    and (auth.uid() = creator_uid or (auth.uid() <> creator_uid and expires_at > now()))
  )
  with check (
    (auth.uid() = creator_uid and status in ('CANCELLED', 'ACCEPTED', 'DECLINED'))
    or (
      auth.uid() <> creator_uid
      and responder_uid = auth.uid()
      and status in ('ACCEPTED', 'DECLINED')
      and (target_email is null or lower(coalesce(auth.jwt() ->> 'email', '')) = lower(target_email))
    )
  );

-- 4. Shared Advances (Initiator WRITE; Receiver strictly READ-ONLY)
create table if not exists public.umboni_advances (
  record_id text primary key,
  pair_id text not null references public.umboni_pairs(pair_id) on delete cascade,
  initiator_uid uuid not null references auth.users(id),
  initiator_name text not null,
  receiver_uid uuid not null references auth.users(id),
  receiver_name text not null,
  status text not null check (status in ('ADVANCED', 'ACCEPTED', 'DECLINED', 'PENDING', 'WITHDRAWN')),
  shared_note text check (shared_note is null or char_length(shared_note) <= 500),
  response_explanation text check (response_explanation is null or char_length(response_explanation) <= 500),
  date_iso text not null check (date_iso ~ '^\d{4}-\d{2}-\d{2}$'),
  event_time_millis bigint not null check (event_time_millis > 0),
  response_time_millis bigint,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_umboni_advances_pair on public.umboni_advances(pair_id, event_time_millis desc);

drop trigger if exists trg_umboni_advances_updated on public.umboni_advances;
create trigger trg_umboni_advances_updated
  before update on public.umboni_advances
  for each row execute function public.umboni_touch_updated_at();

alter table public.umboni_advances enable row level security;

drop policy if exists "advances_member_read" on public.umboni_advances;
create policy "advances_member_read"
  on public.umboni_advances
  for select
  using (public.umboni_is_pair_member(pair_id));

drop policy if exists "advances_initiator_insert" on public.umboni_advances;
create policy "advances_initiator_insert"
  on public.umboni_advances
  for insert
  with check (public.umboni_is_active_initiator(pair_id) and initiator_uid = auth.uid());

drop policy if exists "advances_initiator_update" on public.umboni_advances;
create policy "advances_initiator_update"
  on public.umboni_advances
  for update
  using (public.umboni_is_active_initiator(pair_id))
  with check (public.umboni_is_active_initiator(pair_id));

drop policy if exists "advances_initiator_delete" on public.umboni_advances;
create policy "advances_initiator_delete"
  on public.umboni_advances
  for delete
  using (public.umboni_is_active_initiator(pair_id));

-- 5. Daily Activities (Initiator writes; Receiver reads shared only)
create table if not exists public.umboni_daily_activities (
  record_id text primary key,
  pair_id text references public.umboni_pairs(pair_id) on delete cascade,
  owner_uid uuid not null references auth.users(id),
  owner_name text not null,
  date_iso text not null check (date_iso ~ '^\d{4}-\d{2}-\d{2}$'),
  activity_type text not null check (
    activity_type in ('ADVANCED', 'NOT_INTERESTED', 'NO_ADVANCE', 'RECEIVED', 'ACCEPTED', 'DECLINED', 'PENDING')
  ),
  share_with_partner boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.umboni_daily_activities enable row level security;

drop policy if exists "daily_read_owner_or_shared" on public.umboni_daily_activities;
create policy "daily_read_owner_or_shared"
  on public.umboni_daily_activities
  for select
  using (
    owner_uid = auth.uid()
    or (share_with_partner = true and pair_id is not null and public.umboni_is_pair_member(pair_id))
  );

drop policy if exists "daily_initiator_write" on public.umboni_daily_activities;
create policy "daily_initiator_write"
  on public.umboni_daily_activities
  for insert
  with check (
    owner_uid = auth.uid()
    and (pair_id is null or public.umboni_is_active_initiator(pair_id))
  );

drop policy if exists "daily_initiator_update" on public.umboni_daily_activities;
create policy "daily_initiator_update"
  on public.umboni_daily_activities
  for update
  using (owner_uid = auth.uid() and (pair_id is null or public.umboni_is_active_initiator(pair_id)))
  with check (owner_uid = auth.uid() and (pair_id is null or public.umboni_is_active_initiator(pair_id)));

drop policy if exists "daily_initiator_delete" on public.umboni_daily_activities;
create policy "daily_initiator_delete"
  on public.umboni_daily_activities
  for delete
  using (owner_uid = auth.uid() and (pair_id is null or public.umboni_is_active_initiator(pair_id)));

-- 6. Private Chat Messages (paired members only; immutable sender_uid; prevents unauthorised access)
create table if not exists public.umboni_chat_messages (
  message_id text primary key,
  pair_id text not null references public.umboni_pairs(pair_id) on delete cascade,
  sender_uid uuid not null references auth.users(id),
  sender_name text not null check (char_length(sender_name) between 1 and 60),
  body text not null check (char_length(body) between 1 and 2000),
  linked_record_id text,
  linked_record_label text,
  delivery_status text not null default 'SENT' check (delivery_status in ('QUEUED', 'SENT', 'DELIVERED', 'FAILED')),
  sent_at_millis bigint not null check (sent_at_millis > 0),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_umboni_chat_pair_time on public.umboni_chat_messages(pair_id, sent_at_millis asc);

drop trigger if exists trg_umboni_chat_updated on public.umboni_chat_messages;
create trigger trg_umboni_chat_updated
  before update on public.umboni_chat_messages
  for each row execute function public.umboni_touch_updated_at();

alter table public.umboni_chat_messages enable row level security;

drop policy if exists "chat_pair_member_read" on public.umboni_chat_messages;
create policy "chat_pair_member_read"
  on public.umboni_chat_messages
  for select
  using (public.umboni_is_pair_member(pair_id));

drop policy if exists "chat_pair_member_send" on public.umboni_chat_messages;
create policy "chat_pair_member_send"
  on public.umboni_chat_messages
  for insert
  with check (
    public.umboni_is_pair_member(pair_id)
    and sender_uid = auth.uid()
  );

drop policy if exists "chat_recipient_ack_delivery" on public.umboni_chat_messages;
create policy "chat_recipient_ack_delivery"
  on public.umboni_chat_messages
  for update
  using (public.umboni_is_pair_member(pair_id) and sender_uid <> auth.uid())
  with check (
    public.umboni_is_pair_member(pair_id)
    and sender_uid <> auth.uid()
    and delivery_status in ('DELIVERED')
  );

-- 7. Private Notes (strictly owner-only)
create table if not exists public.umboni_private_notes (
  note_id text primary key,
  owner_uid uuid not null references auth.users(id) on delete cascade,
  target_type text not null check (target_type in ('ADVANCE', 'DAILY')),
  target_id text not null,
  content text not null check (char_length(content) <= 1000),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.umboni_private_notes enable row level security;

drop policy if exists "private_notes_owner_only" on public.umboni_private_notes;
create policy "private_notes_owner_only"
  on public.umboni_private_notes
  for all
  using (auth.uid() = owner_uid)
  with check (auth.uid() = owner_uid);
