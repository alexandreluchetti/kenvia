-- Phase 5: the panel takes conversations over and answers customers (ADR 0009).
-- Both tables already have RLS (V2026_11_30_04); new columns inherit it.

-- who is handling the conversation while the bot is paused, and when the bot was paused or resumed
alter table conversations
    add column assigned_user_id      uuid references users (id),
    add column bot_status_changed_at timestamptz;

-- attendant who wrote a HUMAN message from the panel
alter table messages
    add column author_user_id uuid references users (id);

-- panel list: most recent activity first
create index conversations_last_message_idx on conversations (tenant_id, last_message_at desc);
