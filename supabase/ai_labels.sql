-- AI content labels: speech labels from the ai-title edge function plus on-device people/music signals,
-- and an explicit-speech flag that routes the video to admin review. Idempotent.
begin;

alter table public.videos add column if not exists labels text[] not null default '{}';
alter table public.videos add column if not exists explicit_speech boolean not null default false;

-- Same pattern as is_quran/music_score: the owner sets these at upload; select is table-wide already.
grant insert (labels) on public.videos to authenticated;
grant insert (explicit_speech) on public.videos to authenticated;

commit;
