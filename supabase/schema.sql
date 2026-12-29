-- Unbuilt cloud sync schema for Supabase.
-- Run once in the Supabase SQL editor (or `supabase db push`) for a new project.
-- Every row and every stored file is private to the user who owns it.

-- ── Projects ────────────────────────────────────────────────────────────────
create table if not exists public.projects (
    id           text primary key,
    user_id      uuid not null default auth.uid() references auth.users (id) on delete cascade,
    title        text not null,
    category     text not null,
    spec         jsonb not null,
    origin       text not null default 'SCAN',
    parent_id    text,
    remix_theme  text,
    style_id     text not null default 'technical',
    favorite     boolean not null default false,
    photo_path   text,
    art_path     text,
    -- Client edit times (epoch ms). These decide last-write-wins conflicts.
    created_at   bigint not null,
    updated_at   bigint not null,
    deleted      boolean not null default false,
    -- Server time of the last write. Clients pull rows newer than the last value they saw.
    modified_at  timestamptz not null default now()
);

create index if not exists projects_user_modified on public.projects (user_id, modified_at);

-- Stamp every write with server time and keep ownership fixed.
create or replace function public.projects_touch() returns trigger
language plpgsql as $$
begin
    new.modified_at := clock_timestamp();
    if tg_op = 'UPDATE' then
        new.user_id := old.user_id;
    end if;
    return new;
end $$;

drop trigger if exists projects_touch on public.projects;
create trigger projects_touch before insert or update on public.projects
    for each row execute function public.projects_touch();

alter table public.projects enable row level security;

drop policy if exists "own rows: select" on public.projects;
drop policy if exists "own rows: insert" on public.projects;
drop policy if exists "own rows: update" on public.projects;
drop policy if exists "own rows: delete" on public.projects;

create policy "own rows: select" on public.projects
    for select to authenticated using (user_id = (select auth.uid()));
create policy "own rows: insert" on public.projects
    for insert to authenticated with check (user_id = (select auth.uid()));
create policy "own rows: update" on public.projects
    for update to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy "own rows: delete" on public.projects
    for delete to authenticated using (user_id = (select auth.uid()));

-- ── Storage: photos and generated art ───────────────────────────────────────
-- Files live at project-assets/<user id>/<project id>/<file>.
insert into storage.buckets (id, name, public)
values ('project-assets', 'project-assets', false)
on conflict (id) do nothing;

drop policy if exists "own assets: select" on storage.objects;
drop policy if exists "own assets: insert" on storage.objects;
drop policy if exists "own assets: update" on storage.objects;
drop policy if exists "own assets: delete" on storage.objects;

create policy "own assets: select" on storage.objects
    for select to authenticated
    using (bucket_id = 'project-assets' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "own assets: insert" on storage.objects
    for insert to authenticated
    with check (bucket_id = 'project-assets' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "own assets: update" on storage.objects
    for update to authenticated
    using (bucket_id = 'project-assets' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "own assets: delete" on storage.objects
    for delete to authenticated
    using (bucket_id = 'project-assets' and (storage.foldername(name))[1] = (select auth.uid())::text);
