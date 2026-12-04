create table notifications (
  id varchar(255) primary key,
  recipient_id varchar(255) not null,
  actor_id varchar(255) not null,
  type varchar(32) not null,
  article_id varchar(255),
  read_at TIMESTAMP,
  created_at TIMESTAMP NOT NULL
);

create index idx_notifications_recipient_created on notifications(recipient_id, created_at);
