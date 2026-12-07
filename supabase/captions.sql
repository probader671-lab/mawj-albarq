-- Arabic auto-captions: timed transcript lines [{s,e,t}] (seconds from video start) from the ai-title edge function. Idempotent.
begin;

alter table public.videos add column if not exists captions jsonb not null default '[]'::jsonb;

-- Same pattern as labels: the owner sets it at upload; select is table-wide already.
grant insert (captions) on public.videos to authenticated;

commit;
