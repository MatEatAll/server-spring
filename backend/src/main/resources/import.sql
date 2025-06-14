insert into users (nickname, activated, email) values ('admin', 1, 'test1@email.com');
insert into users (nickname, activated, email) values ('user', 1, 'test2@email.com');

--애플리케이션 시작 시점에 유저 권한 세팅
insert into authority (role_name) values ('ROLE_USER');
insert into authority (role_name) values ('ROLE_ADMIN');

INSERT INTO user_authority (user_id, authority_id) VALUES (1, 1);
INSERT INTO user_authority (user_id, authority_id) VALUES (1, 2);
INSERT INTO user_authority (user_id, authority_id) VALUES (2, 1);




