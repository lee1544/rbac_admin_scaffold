(function () {
  'use strict';

  /**
   * Renders the admin console chrome (sidebar, top bar and permission-denied
   * state) so every page only declares its own content and a few data attributes.
   *
   * Page contract:
   *   <body class="admin-body"
   *         data-title="用户管理"
   *         data-eyebrow="USERS"
   *         data-note-title="..." data-note-text="..."
   *         data-permission="user:view" data-denied-contact="本组织管理员">
   *     <main class="content"> ...page content... </main>
   *   </body>
   */

  var ICONS = {
    overview: '<svg viewBox="0 0 24 24" fill="none"><rect x="4" y="4" width="16" height="16" rx="3" stroke="currentColor" stroke-width="1.8"/><path d="M9 10h6M9 14h4" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>',
    organizations: '<svg viewBox="0 0 24 24" fill="none"><path d="M4 20V8l8-5 8 5v12" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/><path d="M9 20v-6h6v6M8 10h.01M12 10h.01M16 10h.01" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>',
    users: '<svg viewBox="0 0 24 24" fill="none"><circle cx="12" cy="8" r="3.5" stroke="currentColor" stroke-width="1.8"/><path d="M5 20c.7-3.4 3.2-5.5 7-5.5s6.3 2.1 7 5.5" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>',
    roles: '<svg viewBox="0 0 24 24" fill="none"><path d="M12 3l2.4 4.9 5.4.8-3.9 3.8.9 5.4-4.8-2.5-4.8 2.5.9-5.4-3.9-3.8 5.4-.8L12 3z" stroke="currentColor" stroke-width="1.7" stroke-linejoin="round"/></svg>',
    permissions: '<svg viewBox="0 0 24 24" fill="none"><path d="M14.5 9.5a4.5 4.5 0 11-3.2 7.7L4 21.5 2.5 20 4 18.5 2.5 17 5 14.5l1.5 1.5 3-3a4.5 4.5 0 015-3.5z" stroke="currentColor" stroke-width="1.7" stroke-linejoin="round"/><circle cx="16" cy="8" r="1.2" fill="currentColor"/></svg>',
    lock: '<svg viewBox="0 0 24 24" fill="none"><rect x="5" y="10" width="14" height="10" rx="2" stroke="currentColor" stroke-width="1.8"/><path d="M8 10V7a4 4 0 018 0v3" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>',
    logout: '<svg viewBox="0 0 24 24" fill="none"><path d="M9 5H5.5A1.5 1.5 0 004 6.5v11A1.5 1.5 0 005.5 19H9" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/><path d="M14 8l4 4-4 4M18 12H9" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/></svg>',
    menu: '<svg viewBox="0 0 24 24" fill="none"><path d="M4 7h16M4 12h16M4 17h16" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>',
    password: '<svg class="btn-icon" viewBox="0 0 24 24" fill="none" aria-hidden="true"><circle cx="8" cy="12" r="3.5" stroke="currentColor" stroke-width="1.8"/><path d="M11.5 12H21M17 12v3M20 12v2.5" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>',
    profile: '<svg class="btn-icon" viewBox="0 0 24 24" fill="none" aria-hidden="true"><circle cx="12" cy="8" r="3.5" stroke="currentColor" stroke-width="1.8"/><path d="M5 20c.7-3.4 3.2-5.5 7-5.5s6.3 2.1 7 5.5" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>',
    loginLogs: '<svg viewBox="0 0 24 24" fill="none"><rect x="5" y="4" width="14" height="16" rx="2.5" stroke="currentColor" stroke-width="1.8"/><path d="M9 8h6M9 12h6M9 16h4" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/><path d="M15.5 16.5l1.5 1.5 3-3" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/></svg>',
    auditLogs: '<svg viewBox="0 0 24 24" fill="none"><path d="M7 4h10a2 2 0 012 2v14l-3-2-2 2-2-2-2 2-3-2V6a2 2 0 012-2z" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"/><path d="M9 8h6M9 11h6M9 14h4" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>',
    brand: '<svg viewBox="0 0 32 32" fill="none"><path d="M5 7.5h22M5 16h22M5 24.5h22" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/><path d="M10.5 7.5v17M21.5 7.5v17" stroke="currentColor" stroke-width="1.4" stroke-linecap="round" opacity=".5"/></svg>'
  };

  var NAV_GROUPS = [
    {
      label: '',
      items: [
        { href: './index.html', label: '概览', permission: '', icon: ICONS.overview }
      ]
    },
    {
      label: '系统管理',
      items: [
        { href: './organizations.html', label: '组织管理', permission: 'org:view', icon: ICONS.organizations },
        { href: './users.html', label: '用户管理', permission: 'user:view', icon: ICONS.users },
        { href: './roles.html', label: '角色管理', permission: 'role:view', icon: ICONS.roles },
        { href: './permissions.html', label: '权限管理', permission: 'permission:view', icon: ICONS.permissions }
      ]
    },
    {
      label: '安全审计',
      items: [
        { href: './login-logs.html', label: '登录日志', permission: 'login-log:view', icon: ICONS.loginLogs },
        { href: './audit-logs.html', label: '审计日志', permission: 'audit-log:view', icon: ICONS.auditLogs }
      ]
    }
  ];

  function escapeHtml(value) {
    return String(value === null || value === undefined ? '' : value)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function currentFile() {
    var file = window.location.pathname.split('/').pop();
    // Served as /admin or /admin/ rather than /admin/index.html.
    return /\.html$/.test(file) ? file : 'index.html';
  }

  function navGroupHtml(group, activeHref) {
    var links = group.items.map(function (item) {
      var active = item.href === activeHref;
      return '<a class="nav-item' + (active ? ' is-active' : '') + '" href="' + item.href + '"'
        + (active ? ' aria-current="page"' : '')
        + (item.permission ? ' data-any-permission="' + item.permission + '"' : '')
        + '>'
        + '<span class="nav-icon" aria-hidden="true">' + item.icon + '</span>'
        + '<span>' + item.label + '</span>'
        + '</a>';
    }).join('');
    if (!links) {
      return '';
    }
    return '<div class="nav-group" data-nav-group>'
      + (group.label ? '<p class="sidebar-nav-label">' + escapeHtml(group.label) + '</p>' : '')
      + links
      + '</div>';
  }

  function navHtml(activeHref) {
    var groups = NAV_GROUPS.map(function (group) {
      return navGroupHtml(group, activeHref);
    }).join('');

    return ''
      + '<aside id="sidebar" class="sidebar">'
      + '  <div class="sidebar-brand">'
      + '    <span class="brand-mark" aria-hidden="true">' + ICONS.brand + '</span>'
      + '    <div>'
      + '      <strong>RBAC Admin</strong>'
      + '      <span>Management Console</span>'
      + '    </div>'
      + '  </div>'
      + '  <nav class="sidebar-nav" aria-label="管理菜单">'
      + groups
      + '  </nav>'
      + '  <div class="sidebar-note">'
      + '    <span class="note-dot" aria-hidden="true"></span>'
      + '    <strong id="sidebarNoteTitle"></strong>'
      + '    <p id="sidebarNoteText"></p>'
      + '  </div>'
      + '  <div class="sidebar-user">'
      + '    <span id="userAvatar" class="avatar">A</span>'
      + '    <span class="sidebar-user-meta">'
      + '      <strong id="sidebarUserName">-</strong>'
      + '      <small id="sidebarUserOrg">-</small>'
      + '    </span>'
      + '    <button class="icon-btn sidebar-logout" type="button" aria-label="退出登录" title="退出登录" data-logout>'
      + ICONS.logout
      + '    </button>'
      + '  </div>'
      + '</aside>'
      + '<button id="sidebarScrim" class="sidebar-scrim" type="button" aria-label="关闭菜单" hidden></button>';
  }

  function topbarHtml(title, eyebrow) {
    return ''
      + '<header class="topbar">'
      + '  <button id="menuBtn" class="icon-btn menu-btn" type="button" aria-label="打开菜单">'
      + ICONS.menu
      + '  </button>'
      + '  <div class="topbar-title">'
      + '    <p class="eyebrow">' + escapeHtml(eyebrow) + '</p>'
      + '    <h1>' + escapeHtml(title) + '</h1>'
      + '  </div>'
      + '  <div class="topbar-actions">'
      + '    <span class="user-chip">'
      + '      <span class="avatar avatar-sm" id="topbarAvatar">A</span>'
      + '      <span class="user-chip-text">'
      + '        <strong id="topbarUserName">-</strong>'
      + '        <small id="topbarUserOrg">-</small>'
      + '      </span>'
      + '    </span>'
      + '    <button class="btn btn-ghost btn-sm profile-trigger" type="button" aria-label="个人资料" title="个人资料" data-edit-profile>'
      + ICONS.profile
      + '      <span>个人资料</span>'
      + '    </button>'
      + '    <button class="btn btn-ghost btn-sm password-trigger" type="button" aria-label="修改密码" title="修改密码" data-change-password>'
      + ICONS.password
      + '      <span>修改密码</span>'
      + '    </button>'
      + '    <button class="btn btn-ghost btn-sm" type="button" data-logout>退出登录</button>'
      + '  </div>'
      + '</header>';
  }

  function deniedHtml(title, permission, contact) {
    return ''
      + '<div id="pageDenied" class="empty-state panel" hidden>'
      + '  <span class="empty-icon" aria-hidden="true">' + ICONS.lock + '</span>'
      + '  <h2>没有' + escapeHtml(title) + '权限</h2>'
      + '  <p>当前账号缺少 <code>' + escapeHtml(permission) + '</code> 权限，请联系'
      + escapeHtml(contact) + '调整角色。</p>'
      + '  <button class="btn btn-ghost" type="button" data-logout>切换账号</button>'
      + '</div>';
  }

  var body = document.body;
  var main = document.querySelector('body > main.content');
  if (!main) {
    return;
  }

  var title = body.getAttribute('data-title') || document.title.split('|')[0].trim() || '管理后台';
  var eyebrow = body.getAttribute('data-eyebrow') || '';
  var activeHref = './' + currentFile();

  var wrap = document.createElement('div');
  wrap.className = 'main-wrap';
  wrap.innerHTML = topbarHtml(title, eyebrow);

  var permission = body.getAttribute('data-permission');
  if (permission) {
    var contact = body.getAttribute('data-denied-contact') || '本组织管理员';
    main.insertAdjacentHTML('afterbegin', deniedHtml(title, permission, contact));
  }

  var shell = document.createElement('div');
  shell.className = 'app-shell';
  shell.innerHTML = navHtml(activeHref);

  main.parentNode.replaceChild(shell, main);
  shell.appendChild(wrap);
  wrap.appendChild(main);

  // Note text is set through textContent so page authors cannot inject markup.
  var noteTitle = document.getElementById('sidebarNoteTitle');
  var noteText = document.getElementById('sidebarNoteText');
  if (noteTitle) {
    noteTitle.textContent = body.getAttribute('data-note-title') || '最小权限原则';
  }
  if (noteText) {
    noteText.textContent = body.getAttribute('data-note-text')
      || '只给用户分配完成工作所必需的角色，定期检查管理员账号。';
  }
})();
