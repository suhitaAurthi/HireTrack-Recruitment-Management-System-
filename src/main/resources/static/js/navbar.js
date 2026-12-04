(function () {
    const NAV_CACHE_KEY = 'ht_nav_user';

    // Inject unified HireTrack navbar CSS once per page
    if (!document.getElementById('ht-unified-navbar-styles')) {
        const style = document.createElement('style');
        style.id = 'ht-unified-navbar-styles';
        style.textContent = `
            .ht-top-nav {
                background: rgba(255, 255, 255, 0.92) !important;
                backdrop-filter: blur(10px) !important;
                -webkit-backdrop-filter: blur(10px) !important;
                border-bottom: 1px solid rgba(226, 232, 240, 0.85) !important;
                position: sticky !important;
                top: 0 !important;
                z-index: 50 !important;
                width: 100% !important;
                font-family: 'Plus Jakarta Sans', -apple-system, BlinkMacSystemFont, sans-serif !important;
            }
            .ht-nav-content {
                max-width: 1240px !important;
                margin: 0 auto !important;
                padding: 0 1.25rem !important;
                height: 60px !important;
                display: flex !important;
                align-items: center !important;
                justify-content: space-between !important;
                gap: 0.75rem !important;
            }
            .ht-nav-left {
                display: flex !important;
                align-items: center !important;
                gap: 0.9rem !important;
                min-width: 0 !important;
            }
            .ht-brand-link {
                display: flex !important;
                align-items: center !important;
                gap: 10px !important;
                text-decoration: none !important;
                color: #0f172a !important;
                font-weight: 700 !important;
                font-size: 1.125rem !important;
                letter-spacing: -0.025em !important;
                flex-shrink: 0 !important;
            }
            .ht-brand-logo-sq {
                width: 32px !important;
                height: 32px !important;
                background: linear-gradient(135deg, #1e293b, #0f172a) !important;
                color: #ffffff !important;
                border-radius: 8px !important;
                display: flex !important;
                align-items: center !important;
                justify-content: center !important;
                font-size: 0.9rem !important;
                font-weight: 800 !important;
                box-shadow: 0 2px 4px rgba(15, 23, 42, 0.15) !important;
            }
            .ht-nav-divider {
                width: 1px !important;
                height: 20px !important;
                background: #e2e8f0 !important;
                flex-shrink: 0 !important;
            }
            .ht-nav-links {
                display: flex !important;
                align-items: center !important;
                gap: 0.25rem !important;
                overflow-x: auto !important;
                scrollbar-width: none !important;
            }
            .ht-nav-links::-webkit-scrollbar {
                display: none !important;
            }
            .ht-nav-link {
                text-decoration: none !important;
                font-size: 0.8rem !important;
                font-weight: 600 !important;
                color: #64748b !important;
                padding: 6px 9px !important;
                border-radius: 8px !important;
                transition: all 0.15s ease !important;
                white-space: nowrap !important;
                display: inline-flex !important;
                align-items: center !important;
                gap: 5px !important;
            }
            .ht-nav-badge {
                display: inline-flex !important;
                align-items: center !important;
                justify-content: center !important;
                min-width: 18px !important;
                height: 18px !important;
                padding: 0 5px !important;
                border-radius: 9999px !important;
                background: #2563eb !important;
                color: #ffffff !important;
                font-size: 0.68rem !important;
                font-weight: 700 !important;
                line-height: 1 !important;
            }
            .ht-nav-link:hover {
                color: #0f172a !important;
                background: #f1f5f9 !important;
            }
            .ht-nav-link.active {
                color: #2563eb !important;
                background: #eff6ff !important;
            }
            .ht-nav-hidden {
                display: none !important;
            }
            .ht-nav-right {
                display: flex !important;
                align-items: center !important;
                gap: 0.65rem !important;
                flex-shrink: 0 !important;
            }
            .ht-user-identity {
                display: flex !important;
                align-items: center !important;
                gap: 0.5rem !important;
                font-size: 0.8125rem !important;
                color: #334155 !important;
                background: #ffffff !important;
                border: 1px solid #e2e8f0 !important;
                padding: 4px 10px 4px 6px !important;
                border-radius: 9999px !important;
                font-weight: 500 !important;
                box-shadow: 0 1px 2px rgba(0, 0, 0, 0.02) !important;
            }
            .ht-avatar-circle {
                width: 22px !important;
                height: 22px !important;
                background: linear-gradient(135deg, #2563eb, #3b82f6) !important;
                color: #ffffff !important;
                border-radius: 50% !important;
                display: flex !important;
                align-items: center !important;
                justify-content: center !important;
                font-size: 0.65rem !important;
                font-weight: 700 !important;
                flex-shrink: 0 !important;
            }
            .ht-top-nav .role-tag {
                font-size: 0.675rem !important;
                font-weight: 700 !important;
                padding: 2px 6px !important;
                border-radius: 4px !important;
                letter-spacing: 0.04em !important;
                text-transform: uppercase !important;
            }
            .ht-top-nav .role-candidate, .ht-top-nav .role-CANDIDATE {
                background: #eff6ff !important;
                color: #2563eb !important;
            }
            .ht-top-nav .role-recruiter, .ht-top-nav .role-RECRUITER {
                background: #ecfdf5 !important;
                color: #059669 !important;
            }
            .ht-top-nav .role-admin, .ht-top-nav .role-ADMIN {
                background: #faf5ff !important;
                color: #7e22ce !important;
            }
            .ht-btn-signout {
                background: transparent !important;
                border: none !important;
                font-size: 0.8125rem !important;
                color: #64748b !important;
                font-weight: 600 !important;
                cursor: pointer !important;
                padding: 6px 10px !important;
                border-radius: 8px !important;
                transition: all 0.15s ease !important;
                white-space: nowrap !important;
            }
            .ht-btn-signout:hover {
                color: #e11d48 !important;
                background: #fff1f2 !important;
            }
            @media (max-width: 768px) {
                .ht-user-name-text {
                    display: none !important;
                }
                .ht-nav-divider {
                    display: none !important;
                }
                .ht-nav-content {
                    padding: 0 1rem !important;
                    gap: 0.5rem !important;
                }
            }
        `;
        document.head.appendChild(style);
    }

    function getActiveSection(pathname) {
        if (pathname === '/admin.html') return 'admin';
        if (pathname.indexOf('/job/') === 0) return 'jobs';
        if (pathname.indexOf('/team/') === 0) return 'teams';
        if (pathname.indexOf('/interview/ranking') === 0 || pathname.indexOf('/ranking') === 0) return 'rankings';
        if (pathname.indexOf('/interview/') === 0) return 'interviews';
        if (pathname.indexOf('/analytics/') === 0) return 'analytics';
        if (pathname.indexOf('/notifications/') === 0) return 'notifications';
        return 'dashboard';
    }

    function applyUserToNavbar(info) {
        if (!info) return;
        const initialEl = document.getElementById('userInitial');
        const nameEl = document.getElementById('headerUserName');
        const roleEl = document.getElementById('headerUserRole');

        if (initialEl && info.initials) initialEl.textContent = info.initials;
        if (nameEl && info.displayName) nameEl.textContent = info.displayName;
        if (roleEl && info.role) {
            roleEl.textContent = info.role;
            roleEl.className = 'role-tag role-' + info.role.toLowerCase();
        }

        const isAdmin = info.role === 'ADMIN';
        const isStaff = info.role === 'ADMIN' || info.role === 'RECRUITER';

        const adminLink = document.getElementById('adminNavLink');
        const jobManageLink = document.getElementById('jobManageNavLink');
        const teamManageLink = document.getElementById('teamManageNavLink');
        const interviewLink = document.getElementById('interviewNavLink');
        const rankingsLink = document.getElementById('rankingsNavLink');
        const analyticsLink = document.getElementById('analyticsNavLink');

        if (adminLink) adminLink.classList.toggle('ht-nav-hidden', !isAdmin);
        if (jobManageLink) jobManageLink.classList.toggle('ht-nav-hidden', !isStaff);
        if (teamManageLink) teamManageLink.classList.toggle('ht-nav-hidden', !isStaff);
        if (interviewLink) interviewLink.classList.toggle('ht-nav-hidden', !isStaff);
        if (rankingsLink) rankingsLink.classList.toggle('ht-nav-hidden', !isStaff);
        if (analyticsLink) analyticsLink.classList.toggle('ht-nav-hidden', !isStaff);
    }

    function renderUnifiedHeader() {
        const header = document.querySelector('header.top-nav') || document.querySelector('header.ht-top-nav');
        if (!header) return;

        const active = getActiveSection(window.location.pathname);
        header.className = 'top-nav ht-top-nav';
        header.innerHTML = `
            <div class="ht-nav-content">
                <div class="ht-nav-left">
                    <a href="/dashboard.html" class="ht-brand-link">
                        <div class="ht-brand-logo-sq">H</div>
                        <span>HireTrack</span>
                    </a>
                    <div class="ht-nav-divider"></div>
                    <nav class="ht-nav-links" aria-label="Main Navigation">
                        <a href="/dashboard.html" class="ht-nav-link ${active === 'dashboard' ? 'active' : ''}" id="dashboardNavLink">Dashboard</a>
                        <a href="/admin.html" class="ht-nav-link ht-nav-hidden ${active === 'admin' ? 'active' : ''}" id="adminNavLink">Admin Oversight</a>
                        <a href="/job/manage.html" class="ht-nav-link ht-nav-hidden ${active === 'jobs' ? 'active' : ''}" id="jobManageNavLink">Manage Jobs</a>
                        <a href="/team/manage.html" class="ht-nav-link ht-nav-hidden ${active === 'teams' ? 'active' : ''}" id="teamManageNavLink">Teams<span class="ht-nav-badge ht-nav-hidden" id="teamInviteBadge">0</span></a>
                        <a href="/interview/list.html" class="ht-nav-link ht-nav-hidden ${active === 'interviews' ? 'active' : ''}" id="interviewNavLink">Interviews</a>
                        <a href="/interview/ranking.html" class="ht-nav-link ht-nav-hidden ${active === 'rankings' ? 'active' : ''}" id="rankingsNavLink">Rankings</a>
                        <a href="/analytics/dashboard" class="ht-nav-link ht-nav-hidden ${active === 'analytics' ? 'active' : ''}" id="analyticsNavLink">Analytics</a>
                        <a href="/notifications/list.html" class="ht-nav-link ${active === 'notifications' ? 'active' : ''}" id="notificationsNavLink">Notifications</a>
                    </nav>
                </div>
                <div class="ht-nav-right">
                    <div class="ht-user-identity">
                        <div class="ht-avatar-circle" id="userInitial">U</div>
                        <span class="ht-user-name-text" id="headerUserName">Loading...</span>
                        <span class="role-tag role-candidate" id="headerUserRole">USER</span>
                    </div>
                    <button type="button" class="ht-btn-signout" onclick="window.hireTrackSignOut()">Sign Out</button>
                </div>
            </div>
        `;

        // Apply cached user immediately to avoid any visual flash between page navigations
        try {
            const cached = sessionStorage.getItem(NAV_CACHE_KEY);
            if (cached) {
                applyUserToNavbar(JSON.parse(cached));
            }
        } catch (e) {}

        // Refresh authoritative session state from /api/auth/me
        fetch('/api/auth/me')
            .then(function (res) {
                if (!res.ok) return null;
                return res.json();
            })
            .then(function (user) {
                if (!user) return;
                const displayName = user.firstName
                    ? (user.firstName + (user.lastName ? ' ' + user.lastName : ''))
                    : user.username;
                const initials = ((user.firstName ? user.firstName[0] : '') +
                    (user.lastName ? user.lastName[0] : (!user.firstName && user.username ? user.username[0] : 'U'))).toUpperCase();
                const role = (user.roles && user.roles.length > 0)
                    ? user.roles[0].replace('ROLE_', '')
                    : 'CANDIDATE';

                const info = { displayName: displayName, initials: initials, role: role };
                try {
                    sessionStorage.setItem(NAV_CACHE_KEY, JSON.stringify(info));
                } catch (e) {}
                applyUserToNavbar(info);

                if (role === 'RECRUITER' || role === 'ADMIN') {
                    fetch('/api/teams/invitations/pending')
                        .then(function (r) { return r.ok ? r.json() : []; })
                        .then(function (invites) {
                            const badge = document.getElementById('teamInviteBadge');
                            if (badge && Array.isArray(invites) && invites.length > 0) {
                                badge.textContent = String(invites.length);
                                badge.classList.remove('ht-nav-hidden');
                            }
                        })
                        .catch(function () {});
                }
            })
            .catch(function () {});
    }

    window.hireTrackSignOut = async function () {
        try {
            sessionStorage.removeItem(NAV_CACHE_KEY);
            await fetch('/api/auth/logout', { method: 'POST' });
        } finally {
            window.location.replace('/login.html');
        }
    };

    if (document.querySelector('header.top-nav') || document.querySelector('header.ht-top-nav')) {
        renderUnifiedHeader();
    } else {
        document.addEventListener('DOMContentLoaded', renderUnifiedHeader);
    }
})();
