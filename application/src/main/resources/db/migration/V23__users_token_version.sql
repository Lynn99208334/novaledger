-- 停用帳號時遞增；token 指紋含此版本，停用前發出的登入重新啟用後仍失效（PAC-176）
ALTER TABLE users
    ADD COLUMN token_version INT NOT NULL DEFAULT 0;
