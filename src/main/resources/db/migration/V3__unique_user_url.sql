DELETE FROM urls a
    USING urls b
WHERE a.id > b.id
  AND a.user_id = b.user_id
  AND a.original_url = b.original_url;

ALTER TABLE urls
    ADD CONSTRAINT uq_user_original_url UNIQUE (user_id, original_url);