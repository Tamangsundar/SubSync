(function () {
    const themeKey = 'subsync-theme';
    const themeButtons = Array.from(document.querySelectorAll('#themeToggle, #mobileThemeToggle'));

    function applyTheme(isDark) {
        document.body.classList.toggle('dark-mode', isDark);
        themeButtons.forEach(button => {
            const icon = button.querySelector('.theme-knob i');
            const label = isDark ? 'Switch to light mode' : 'Switch to dark mode';
            button.setAttribute('aria-label', label);
            button.setAttribute('title', label);
            if (icon) icon.className = isDark ? 'bi bi-moon-stars-fill' : 'bi bi-sun-fill';
        });
    }

    let isDark = false;
    try {
        isDark = window.localStorage.getItem(themeKey) === 'dark';
    } catch (error) {
        // Keep the page usable when browser storage is disabled.
    }
    applyTheme(isDark);

    themeButtons.forEach(button => {
        button.addEventListener('click', () => {
            isDark = !document.body.classList.contains('dark-mode');
            applyTheme(isDark);
            try {
                window.localStorage.setItem(themeKey, isDark ? 'dark' : 'light');
            } catch (error) {
                // Theme still changes for this page view when storage is disabled.
            }
        });
    });

    const welcomeName = document.getElementById('welcomeName');
    const desktopAvatar = document.getElementById('userAvatar');
    const mobileAvatar = document.getElementById('mobileUserAvatar');
    const loginAction = document.getElementById('loginAction');
    const logoutAction = document.getElementById('logoutAction');

    fetch('UserServlet', { cache: 'no-store', credentials: 'same-origin' })
        .then(response => {
            if (!response.ok) throw new Error('No signed-in user');
            return response.json();
        })
        .then(user => {
            const fullname = typeof user.fullname === 'string' ? user.fullname.trim() : '';
            if (!fullname) return;
            if (welcomeName) welcomeName.textContent = fullname;
            const initials = fullname.split(/\s+/).slice(0, 2).map(part => part.charAt(0)).join('').toUpperCase();
            if (desktopAvatar) desktopAvatar.textContent = initials;
            if (mobileAvatar) mobileAvatar.textContent = initials;
            if (loginAction) loginAction.classList.add('d-none');
            if (logoutAction) logoutAction.classList.remove('d-none');
        })
        .catch(() => {
            if (welcomeName) welcomeName.textContent = 'Guest';
            if (desktopAvatar) desktopAvatar.textContent = 'G';
            if (mobileAvatar) mobileAvatar.textContent = 'G';
            if (logoutAction) logoutAction.classList.add('d-none');
            if (loginAction) loginAction.classList.remove('d-none');
        });
})();
