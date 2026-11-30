create index if not exists idx_comments_article_id on comments(article_id);
create index if not exists idx_follows_user_id_follow_id on follows(user_id, follow_id);
