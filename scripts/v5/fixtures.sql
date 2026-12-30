insert into iam_user(id, sso_subject, username, display_name, department, create_by, update_by)
select key, 'cimi-local-' || key, 'cimi-local-' || key, display, '产品研发中心', 'local', 'local'
from (values ('me','林澈'),('yan','陈研'),('lu','陆辰'),('guest','顾言')) account(key, display)
on conflict (id) do nothing;

insert into iam_user_role(id, user_id, role_code, granted_by, create_by, update_by)
values ('cimi-local-admin', 'me', 'ADMIN', 'local', 'local', 'local')
on conflict do nothing;
