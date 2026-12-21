-- erp-user Flyway V2: 초기 ADMIN 계정 시드
-- 초기 비밀번호는 팀에만 따로 공유. PENDING이라 첫 로그인 후 비밀번호 변경이 강제됨.

INSERT INTO users (employee_number, name, role, tenancy_type, warehouse_id, warehouse_name, status)
VALUES ('ADMIN', '시스템 관리자', 'ADMIN', 'HQ', NULL, '본사', 'PENDING');

INSERT INTO user_credentials (user_id, password_hash, is_password_change_required)
SELECT id, '$2y$10$jThFaoRS97g5sVaLBH3QDeJdukJRti7ozG7vlJHUGiNZr9Zy56R.6', TRUE
FROM users
WHERE employee_number = 'ADMIN';
