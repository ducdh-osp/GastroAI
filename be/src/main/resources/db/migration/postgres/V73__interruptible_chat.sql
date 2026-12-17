ALTER TABLE chat_sessions ADD COLUMN client_conversation_id VARCHAR(64);
CREATE UNIQUE INDEX uq_chat_session_client ON chat_sessions(patient_id, client_conversation_id);

ALTER TABLE chat_messages ADD COLUMN generation_status VARCHAR(20) NOT NULL DEFAULT 'sent';
ALTER TABLE chat_messages ADD COLUMN client_request_id VARCHAR(64);
CREATE UNIQUE INDEX uq_chat_message_request ON chat_messages(session_id, client_request_id, sender);
ALTER TABLE chat_messages ADD CONSTRAINT ck_chat_generation_status
    CHECK (generation_status IN ('replying', 'sent', 'stopped', 'failed'));
