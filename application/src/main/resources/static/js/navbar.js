// 登入狀態只靠伺服器設的 HttpOnly Cookie；這裡不讀寫任何憑證。
// 使用者名稱由伺服器端（Thymeleaf）直接渲染在 #navUsername。

function initNavbar() {
    const userDropdownItem = document.getElementById('userDropdownItem');
    const loginLinkItem = document.getElementById('loginLinkItem');

    // userDropdownItem 是必要元素；loginLinkItem 在 Admin topnav 不存在，允許 null
    if (!userDropdownItem) return;

    const navUsername = document.getElementById('navUsername');
    const loggedIn = !!(navUsername && navUsername.textContent.trim());

    if (loggedIn) {
        userDropdownItem.classList.remove('d-none-init');
        if (loginLinkItem) loginLinkItem.classList.add('d-none-init');
    } else {
        userDropdownItem.classList.add('d-none-init');
        if (loginLinkItem) loginLinkItem.classList.remove('d-none-init');
    }
}

async function handleLogout() {
    try {
        // Cookie 會自動帶上；伺服器端負責作廢憑證並清除 Cookie
        await fetch('/api/auth/logout', { method: 'POST', credentials: 'same-origin' });
    } catch (e) {
        console.warn('Logout API call failed, proceeding with redirect', e);
    }
    window.location.href = '/page/login';
}

function redirectToLogin() {
    window.location.href = '/page/login';
}

async function apiFetch(url, options = {}) {
    const response = await fetch(url, { credentials: 'same-origin', ...options });

    if (response.status === 401 || response.status === 403) {
        redirectToLogin();
        return null;
    }

    return response;
}

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', () => {
        initNavbar();
        const logoutBtn = document.getElementById('logoutBtn');
        if (logoutBtn) logoutBtn.addEventListener('click', handleLogout);
    });
} else {
    initNavbar();
    const logoutBtn = document.getElementById('logoutBtn');
    if (logoutBtn) logoutBtn.addEventListener('click', handleLogout);
}
