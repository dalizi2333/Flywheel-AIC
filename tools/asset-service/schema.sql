-- Run explicitly with --migrate against the writer. One schema for all realms.
BEGIN;
CREATE TABLE IF NOT EXISTS fw_asset (
    realm text NOT NULL,
    digest text NOT NULL CHECK (digest ~ '^[0-9a-f]{64}$'),
    body bytea NOT NULL CHECK (octet_length(body) BETWEEN 5125 AND 180224),
    PRIMARY KEY (realm, digest)
);
CREATE TABLE IF NOT EXISTS fw_entitlement (
    realm text NOT NULL,
    subject uuid NOT NULL,
    digest text NOT NULL,
    PRIMARY KEY (realm, subject, digest),
    FOREIGN KEY (realm, digest) REFERENCES fw_asset
);
CREATE TABLE IF NOT EXISTS fw_binding (
    realm text NOT NULL,
    subject uuid NOT NULL,
    adapter text NOT NULL,
    target text NOT NULL,
    revision bigint NOT NULL CHECK (revision > 0),
    digest text,
    PRIMARY KEY (realm, subject, adapter, target),
    FOREIGN KEY (realm, digest) REFERENCES fw_asset
);
COMMIT;
