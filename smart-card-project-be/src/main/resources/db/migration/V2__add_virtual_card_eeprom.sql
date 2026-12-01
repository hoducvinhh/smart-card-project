ALTER TABLE smart_cards
    ADD COLUMN virtual_card_eeprom BYTEA,
    ADD COLUMN eeprom_sync_pending BOOLEAN NOT NULL DEFAULT FALSE;
