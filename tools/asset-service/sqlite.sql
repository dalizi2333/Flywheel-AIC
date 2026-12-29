-- Local author-owned content and local permissions only. No session or cloud cache.
CREATE TABLE IF NOT EXISTS fw_asset (
    realm TEXT NOT NULL,
    digest TEXT NOT NULL CHECK (length(digest) = 64 AND digest NOT GLOB '*[^0-9a-f]*'),
    body BLOB NOT NULL CHECK (length(body) BETWEEN 5125 AND 180224),
    PRIMARY KEY (realm, digest)
) STRICT;
CREATE TABLE IF NOT EXISTS fw_entitlement (
    realm TEXT NOT NULL,
    subject TEXT NOT NULL CHECK (length(subject) = 36),
    digest TEXT NOT NULL,
    PRIMARY KEY (realm, subject, digest),
    FOREIGN KEY (realm, digest) REFERENCES fw_asset
) STRICT;
CREATE TABLE IF NOT EXISTS fw_binding (
    realm TEXT NOT NULL,
    subject TEXT NOT NULL CHECK (length(subject) = 36),
    adapter TEXT NOT NULL,
    target TEXT NOT NULL,
    revision INTEGER NOT NULL CHECK (revision > 0),
    digest TEXT,
    PRIMARY KEY (realm, subject, adapter, target),
    FOREIGN KEY (realm, digest) REFERENCES fw_asset
) STRICT;
