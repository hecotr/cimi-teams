-- Sender-only reconciliation of delivered messages after a refresh.
create index idx_msg_send_receipt
    on im_message_send_dedup (conversation_id, sender_member_id, message_id)
    where is_delete = 0;

-- A queued item may be checked by several workers or move between wait reasons.
alter table mb_mailbox_item add column concurrency_guarded boolean not null default false;
