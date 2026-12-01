CREATE TABLE admins (
    id UUID PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(120) NOT NULL,
    role VARCHAR(30) NOT NULL DEFAULT 'ADMIN',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE smart_cards (
    id UUID PRIMARY KEY,
    card_uid VARCHAR(64) NOT NULL UNIQUE,
    status VARCHAR(20) NOT NULL,
    pin_hash VARCHAR(255) NOT NULL,
    pin_salt BYTEA NOT NULL,
    pin_attempts_remaining INT NOT NULL,
    max_pin_attempts INT NOT NULL,
    pin_kdf_salt BYTEA NOT NULL,
    pin_wrapped_dek BYTEA NOT NULL,
    pin_wrap_iv BYTEA NOT NULL,
    admin_wrapped_dek BYTEA NOT NULL,
    admin_wrap_iv BYTEA NOT NULL,
    profile_iv BYTEA NOT NULL,
    encrypted_profile BYTEA NOT NULL,
    avatar_iv BYTEA,
    encrypted_avatar BYTEA,
    avatar_content_type VARCHAR(50),
    locked_at TIMESTAMPTZ,
    deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_smart_cards_status ON smart_cards (status);
CREATE INDEX idx_smart_cards_deleted_at ON smart_cards (deleted_at);

CREATE TABLE card_audit_logs (
    id UUID PRIMARY KEY,
    card_id UUID REFERENCES smart_cards(id) ON DELETE SET NULL,
    card_uid VARCHAR(64),
    actor_type VARCHAR(20) NOT NULL,
    actor_id VARCHAR(100),
    action VARCHAR(50) NOT NULL,
    result_status VARCHAR(20) NOT NULL,
    detail TEXT,
    client_ip VARCHAR(45),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_audit_logs_card_uid ON card_audit_logs (card_uid);
CREATE INDEX idx_audit_logs_action ON card_audit_logs (action);
CREATE INDEX idx_audit_logs_actor_type ON card_audit_logs (actor_type);
CREATE INDEX idx_audit_logs_created_at ON card_audit_logs (created_at DESC);
