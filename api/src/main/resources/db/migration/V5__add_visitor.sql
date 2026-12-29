-- Online, each visitor has a space of their own and can't see the others (Visitor.java).
-- On your own computer there is one space, named 'local': everything saved before this file goes there.

ALTER TABLE job_posting ADD COLUMN visitor TEXT;
UPDATE job_posting SET visitor = 'local';
ALTER TABLE job_posting ALTER COLUMN visitor SET NOT NULL; -- no default: a row without a visitor must be refused

ALTER TABLE cv ADD COLUMN visitor TEXT;
UPDATE cv SET visitor = 'local';
ALTER TABLE cv ALTER COLUMN visitor SET NOT NULL;

-- The same ad or the same file is one row for each visitor, no longer one row for everybody.
ALTER TABLE job_posting DROP CONSTRAINT job_posting_content_hash_key;
ALTER TABLE job_posting ADD CONSTRAINT job_posting_visitor_content_hash_key UNIQUE (visitor, content_hash);
ALTER TABLE cv DROP CONSTRAINT cv_file_sha256_key;
ALTER TABLE cv ADD CONSTRAINT cv_visitor_file_sha256_key UNIQUE (visitor, file_sha256);

-- "The newest" is now the newest of one visitor.
DROP INDEX job_posting_newest;
CREATE INDEX job_posting_newest ON job_posting (visitor, created_at DESC);
DROP INDEX cv_newest;
CREATE INDEX cv_newest ON cv (visitor, uploaded_at DESC);
