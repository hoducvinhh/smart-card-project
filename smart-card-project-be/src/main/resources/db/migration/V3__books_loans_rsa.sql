ALTER TABLE smart_cards
    ADD COLUMN card_public_key BYTEA,
    ADD COLUMN public_key_algorithm VARCHAR(40);

CREATE TABLE books (
    id UUID PRIMARY KEY,
    book_code VARCHAR(50) NOT NULL UNIQUE,
    title VARCHAR(200) NOT NULL,
    author VARCHAR(150) NOT NULL,
    category VARCHAR(100) NOT NULL,
    total_quantity INT NOT NULL CHECK (total_quantity >= 0),
    available_quantity INT NOT NULL CHECK (available_quantity >= 0),
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_books_status ON books (status);
CREATE INDEX idx_books_category ON books (category);

CREATE TABLE loan_challenges (
    id UUID PRIMARY KEY,
    card_uid VARCHAR(64) NOT NULL,
    action VARCHAR(20) NOT NULL,
    target_ref VARCHAR(100) NOT NULL,
    nonce VARCHAR(64) NOT NULL UNIQUE,
    payload_text TEXT NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    used BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_loan_challenges_card_uid ON loan_challenges (card_uid);

CREATE TABLE borrow_records (
    id UUID PRIMARY KEY,
    card_id UUID NOT NULL REFERENCES smart_cards(id),
    card_uid VARCHAR(64) NOT NULL,
    book_id UUID NOT NULL REFERENCES books(id),
    book_code VARCHAR(50) NOT NULL,
    status VARCHAR(30) NOT NULL,
    borrowed_at TIMESTAMPTZ NOT NULL,
    due_date TIMESTAMPTZ NOT NULL,
    returned_at TIMESTAMPTZ,
    renewal_count INT NOT NULL DEFAULT 0,
    max_renewals INT NOT NULL DEFAULT 2,
    overdue_days INT NOT NULL DEFAULT 0,
    fine_amount NUMERIC(12, 2) NOT NULL DEFAULT 0,
    fine_status VARCHAR(20) NOT NULL DEFAULT 'NONE',
    borrow_payload TEXT NOT NULL,
    borrow_signature_b64 TEXT NOT NULL,
    return_payload TEXT,
    return_signature_b64 TEXT,
    signature_verified BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_borrow_records_card_uid ON borrow_records (card_uid);
CREATE INDEX idx_borrow_records_book_code ON borrow_records (book_code);
CREATE INDEX idx_borrow_records_status ON borrow_records (status);
CREATE INDEX idx_borrow_records_due_date ON borrow_records (due_date);
