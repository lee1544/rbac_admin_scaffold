(function () {
  'use strict';

  var RBAC = window.RBAC;
  var currentUser = null;

  function el(id) {
    return document.getElementById(id);
  }

  function permissionsOf(user) {
    return user && Array.isArray(user.permissions) ? user.permissions : [];
  }

  function requiredList(value) {
    if (!value) {
      return [];
    }
    if (Array.isArray(value)) {
      return value;
    }
    return String(value).split(/[\s,]+/).filter(function (item) {
      return item.length > 0;
    });
  }

  function can(required) {
    var list = requiredList(required);
    if (list.length === 0) {
      return true;
    }
    var permissions = permissionsOf(currentUser);
    return list.some(function (permission) {
      return permissions.indexOf(permission) !== -1;
    });
  }

  function isSuperAdmin() {
    var roles = currentUser && Array.isArray(currentUser.roles) ? currentUser.roles : [];
    return roles.indexOf('SUPER_ADMIN') !== -1;
  }

  function applyUser(user) {
    currentUser = user;
    var name = user.realName || user.username || '-';
    var org = user.orgName || (Array.isArray(user.roles) ? user.roles.join(' / ') : '') || '-';
    var avatar = RBAC.initials(user);
    var pairs = [
      ['userAvatar', avatar],
      ['topbarAvatar', avatar],
      ['sidebarUserName', name],
      ['sidebarUserOrg', org],
      ['topbarUserName', name],
      ['topbarUserOrg', org]
    ];
    pairs.forEach(function (pair) {
      var node = el(pair[0]);
      if (node) {
        node.textContent = pair[1];
      }
    });
    if (el('userAvatar')) {
      el('userAvatar').hidden = false;
    }
  }

  function applyPermissionVisibility(root) {
    var scope = root || document;
    var nodes = scope.querySelectorAll('[data-any-permission]');
    Array.prototype.forEach.call(nodes, function (node) {
      var allowed = can(node.getAttribute('data-any-permission'));
      node.hidden = !allowed;
    });
    // A menu group title is meaningless when every item under it is hidden.
    Array.prototype.forEach.call(scope.querySelectorAll('[data-nav-group]'), function (group) {
      var items = group.querySelectorAll('[data-any-permission]');
      if (!items.length) {
        return;
      }
      var visible = false;
      Array.prototype.forEach.call(items, function (item) {
        if (!item.hidden) {
          visible = true;
        }
      });
      group.hidden = !visible;
    });
  }

  function applyPageAccess(permission) {
    var allowed = !permission || can(permission);
    var denied = el('pageDenied');
    var content = el('pageContent');
    if (denied) {
      denied.hidden = allowed;
    }
    if (content) {
      content.hidden = !allowed;
    }
    return allowed;
  }

  function toggleSidebar() {
    var sidebar = el('sidebar');
    var scrim = el('sidebarScrim');
    if (!sidebar || !scrim) {
      return;
    }
    var open = !sidebar.classList.contains('is-open');
    sidebar.classList.toggle('is-open', open);
    document.body.classList.toggle('nav-open', open);
    scrim.hidden = !open;
  }

  function closeSidebar() {
    var sidebar = el('sidebar');
    var scrim = el('sidebarScrim');
    if (sidebar) {
      sidebar.classList.remove('is-open');
    }
    if (scrim) {
      scrim.hidden = true;
    }
    document.body.classList.remove('nav-open');
  }

  async function logout() {
    try {
      await RBAC.api('/api/auth/logout', {
        method: 'POST',
        timeout: 5000,
        redirectOn401: false
      });
    } catch (e) {
    }
    RBAC.clearAuth();
    RBAC.redirectToLogin();
  }

  function bindChrome() {
    var menuBtn = el('menuBtn');
    var scrim = el('sidebarScrim');
    if (menuBtn) {
      menuBtn.addEventListener('click', toggleSidebar);
    }
    if (scrim) {
      scrim.addEventListener('click', closeSidebar);
    }
    Array.prototype.forEach.call(document.querySelectorAll('[data-logout]'), function (button) {
      button.addEventListener('click', logout);
    });
    document.addEventListener('click', function (event) {
      if (!event.target.closest) {
        return;
      }
      var profileTrigger = event.target.closest('[data-edit-profile]');
      if (profileTrigger) {
        event.preventDefault();
        editProfile();
        return;
      }
      var trigger = event.target.closest('[data-change-password]');
      if (!trigger) {
        return;
      }
      event.preventDefault();
      changePassword();
    });
    Array.prototype.forEach.call(document.querySelectorAll('.sidebar-nav .nav-item'), function (link) {
      link.addEventListener('click', closeSidebar);
    });
  }

  function refreshUserInfo(pagePermission) {
    return RBAC.api('/api/auth/userinfo', { timeout: 10000 }).then(function (fresh) {
      if (!fresh) {
        return null;
      }
      RBAC.saveUser(fresh);
      applyUser(fresh);
      applyPermissionVisibility(document);
      applyPageAccess(pagePermission);
      return fresh;
    }, function (error) {
      if (error.status !== 401) {
        RBAC.toast(error.message || '无法获取账号信息', 'error');
      }
      return null;
    });
  }

  async function init(options) {
    var config = options || {};
    if (!RBAC.getToken()) {
      RBAC.redirectToLogin();
      return null;
    }

    bindChrome();

    var user = RBAC.getUser();
    if (user && (!config.permission || can(config.permission))) {
      applyUser(user);
      applyPermissionVisibility(document);
      applyPageAccess(config.permission);
      refreshUserInfo(config.permission);
      return user;
    }

    var fresh = await refreshUserInfo(config.permission);
    if (fresh) {
      user = fresh;
    }

    if (!user) {
      RBAC.clearAuth();
      RBAC.redirectToLogin('expired');
      return null;
    }

    applyUser(user);
    applyPermissionVisibility(document);
    applyPageAccess(config.permission);
    return user;
  }

  function confirmAction(options) {
    var config = options || {};
    return new Promise(function (resolve) {
      var modal = document.createElement('div');
      modal.className = 'modal is-open confirm-modal';
      modal.innerHTML = ''
        + '<div class="modal-card confirm-card" role="dialog" aria-modal="true" aria-labelledby="confirmTitle">'
        + '  <div class="modal-head">'
        + '    <div>'
        + '      <p class="eyebrow">CONFIRM</p>'
        + '      <h2 id="confirmTitle"></h2>'
        + '    </div>'
        + '  </div>'
        + '  <p class="confirm-message"></p>'
        + '  <div class="modal-foot">'
        + '    <button class="btn btn-ghost" type="button" data-confirm-cancel>取消</button>'
        + '    <button class="btn ' + (config.danger ? 'btn-danger' : 'btn-primary') + '" type="button" data-confirm-ok></button>'
        + '  </div>'
        + '</div>';

      modal.querySelector('h2').textContent = config.title || '请确认操作';
      modal.querySelector('.confirm-message').textContent = config.message || '';
      var ok = modal.querySelector('[data-confirm-ok]');
      ok.textContent = config.confirmText || '确认';
      document.body.appendChild(modal);

      function close(result) {
        if (modal.parentNode) {
          modal.parentNode.removeChild(modal);
        }
        document.removeEventListener('keydown', onKey);
        resolve(result);
      }

      function onKey(event) {
        if (event.key === 'Escape') {
          close(false);
        }
      }

      ok.addEventListener('click', function () {
        close(true);
      });
      modal.querySelector('[data-confirm-cancel]').addEventListener('click', function () {
        close(false);
      });
      modal.addEventListener('click', function (event) {
        if (event.target === modal) {
          close(false);
        }
      });
      document.addEventListener('keydown', onKey);
      ok.focus();
    });
  }

  function editProfile() {
    var cached = currentUser || RBAC.getUser();
    if (document.querySelector('.profile-modal')) {
      return;
    }

    var modal = document.createElement('div');
    modal.className = 'modal is-open profile-modal';
    modal.innerHTML = ''
      + '<div class="modal-card" role="dialog" aria-modal="true" aria-labelledby="profileModalTitle">'
      + '  <div class="modal-head">'
      + '    <div>'
      + '        <p class="eyebrow">PROFILE</p>'
      + '        <h2 id="profileModalTitle">个人资料</h2>'
      + '        <p class="muted">用户名、所属组织和角色由管理员维护，姓名可以自行修改。</p>'
      + '    </div>'
      + '    <button class="icon-btn modal-close" type="button" data-profile-cancel aria-label="关闭">'
      + '      <svg viewBox="0 0 24 24" fill="none"><path d="M6 6l12 12M18 6L6 18" stroke="currentColor" stroke-width="1.9" stroke-linecap="round"/></svg>'
      + '    </button>'
      + '  </div>'
      + '  <form id="profileForm" novalidate>'
      + '    <div class="form-grid">'
      + '      <label class="field">'
      + '        <span class="field-label">用户名</span>'
      + '        <input id="profileUsername" type="text" readonly>'
      + '      </label>'
      + '      <label class="field">'
      + '        <span class="field-label">所属组织</span>'
      + '        <input id="profileOrg" type="text" readonly>'
      + '      </label>'
      + '      <label class="field field-full">'
      + '        <span class="field-label">姓名 <em>*</em></span>'
      + '        <input id="profileRealName" type="text" maxlength="50" autocomplete="off">'
      + '      </label>'
      + '    </div>'
      + '    <div class="profile-meta">'
      + '      <span class="field-label">角色</span>'
      + '      <span id="profileRoles" class="badge-list"><span class="muted">-</span></span>'
      + '    </div>'
      + '    <p id="profileFormError" class="alert alert-error" role="alert" hidden></p>'
      + '    <div class="modal-foot profile-foot">'
      + '      <button id="logoutAllBtn" class="btn btn-ghost btn-danger-ghost" type="button">退出所有设备</button>'
      + '      <span class="modal-foot-spacer"></span>'
      + '      <button class="btn btn-ghost" type="button" data-profile-cancel>取消</button>'
      + '      <button id="profileSubmitBtn" class="btn btn-primary" type="submit">保存资料</button>'
      + '    </div>'
      + '  </form>'
      + '</div>';
    document.body.appendChild(modal);

    var form = modal.querySelector('#profileForm');
    var usernameInput = modal.querySelector('#profileUsername');
    var orgInput = modal.querySelector('#profileOrg');
    var realNameInput = modal.querySelector('#profileRealName');
    var rolesNode = modal.querySelector('#profileRoles');
    var errorBox = modal.querySelector('#profileFormError');
    var submitButton = modal.querySelector('#profileSubmitBtn');
    var logoutAllButton = modal.querySelector('#logoutAllBtn');
    var closing = false;

    function render(user) {
      usernameInput.value = user.username || '-';
      orgInput.value = user.orgName || '-';
      realNameInput.value = user.realName || '';
      rolesNode.textContent = '';
      var roles = Array.isArray(user.roles) ? user.roles : [];
      if (roles.length === 0) {
        var empty = document.createElement('span');
        empty.className = 'muted';
        empty.textContent = '-';
        rolesNode.appendChild(empty);
        return;
      }
      roles.forEach(function (role) {
        var badge = document.createElement('span');
        badge.className = 'role-badge';
        badge.textContent = role;
        rolesNode.appendChild(badge);
      });
    }

    function showError(message) {
      errorBox.textContent = message;
      errorBox.hidden = false;
    }

    function close() {
      if (closing) {
        return;
      }
      closing = true;
      modal.classList.remove('is-open');
      document.removeEventListener('keydown', onKey);
      setTimeout(function () {
        if (modal.parentNode) {
          modal.parentNode.removeChild(modal);
        }
      }, 180);
    }

    function onKey(event) {
      if (event.key === 'Escape') {
        close();
      }
    }

    if (cached) {
      render(cached);
    }
    RBAC.api('/api/auth/profile', { timeout: 10000 }).then(function (user) {
      if (user) {
        render(user);
      }
    }, function (error) {
      if (error.status !== 401) {
        RBAC.toast(error.message || '个人资料加载失败', 'error');
      }
    });

    Array.prototype.forEach.call(modal.querySelectorAll('[data-profile-cancel]'), function (button) {
      button.addEventListener('click', close);
    });
    modal.addEventListener('click', function (event) {
      if (event.target === modal) {
        close();
      }
    });
    document.addEventListener('keydown', onKey);

    form.addEventListener('submit', async function (event) {
      event.preventDefault();
      errorBox.hidden = true;
      var realName = realNameInput.value.trim();
      if (!realName) {
        showError('请输入姓名');
        realNameInput.focus();
        return;
      }

      RBAC.setButtonLoading(submitButton, true, '保存中...');
      try {
        var updated = await RBAC.api('/api/auth/profile', {
          method: 'PUT',
          body: { realName: realName }
        });
        if (updated) {
          currentUser = updated;
          RBAC.saveUser(updated);
          applyUser(updated);
        }
        RBAC.toast('个人资料已更新', 'success');
        close();
      } catch (e) {
        showError(e.message || '保存失败，请稍后重试');
      } finally {
        RBAC.setButtonLoading(submitButton, false);
      }
    });

    logoutAllButton.addEventListener('click', async function () {
      var confirmed = await confirmAction({
        title: '退出所有设备',
        message: '这会立即使所有已登录设备失效，包括当前会话。确定继续吗？',
        confirmText: '全部退出',
        danger: true
      });
      if (!confirmed) {
        return;
      }
      RBAC.setButtonLoading(logoutAllButton, true, '正在退出...');
      try {
        await RBAC.api('/api/auth/logout-all', { method: 'POST' });
        close();
        RBAC.clearAuth();
        window.location.replace(RBAC.loginUrl('logout-all'));
      } catch (e) {
        RBAC.setButtonLoading(logoutAllButton, false);
        showError(e.message || '退出所有设备失败，请稍后重试');
      }
    });

    setTimeout(function () {
      realNameInput.focus();
    }, 80);
  }

  function changePassword() {
    var user = currentUser || RBAC.getUser();
    if (!user || !user.id) {
      RBAC.toast('正在加载账号信息，请稍候', 'info');
      return;
    }

    if (document.querySelector('.password-modal')) {
      return;
    }

    var modal = document.createElement('div');
    modal.className = 'modal is-open password-modal';
    modal.innerHTML = ''
      + '<div class="modal-card" role="dialog" aria-modal="true" aria-labelledby="passwordModalTitle">'
      + '  <div class="modal-head">'
      + '    <div>'
      + '      <p class="eyebrow">PASSWORD</p>'
      + '      <h2 id="passwordModalTitle">修改密码</h2>'
      + '      <p class="muted">修改成功后，下次登录请使用新密码。</p>'
      + '    </div>'
      + '    <button class="icon-btn modal-close" type="button" data-password-cancel aria-label="关闭">'
      + '      <svg viewBox="0 0 24 24" fill="none"><path d="M6 6l12 12M18 6L6 18" stroke="currentColor" stroke-width="1.9" stroke-linecap="round"/></svg>'
      + '    </button>'
      + '  </div>'
      + '  <form id="passwordForm" novalidate>'
      + '    <div class="form-grid">'
      + '      <label class="field field-full">'
      + '        <span class="field-label">当前密码 <em>*</em></span>'
      + '        <input id="oldPassword" type="password" maxlength="50" autocomplete="current-password">'
      + '      </label>'
      + '      <label class="field field-full">'
      + '        <span class="field-label">新密码 <em>*</em></span>'
      + '        <input id="newPassword" type="password" maxlength="50" autocomplete="new-password">'
      + '        <span class="field-hint">6-50 个字符，建议包含字母、数字和符号。</span>'
      + '      </label>'
      + '      <label class="field field-full">'
      + '        <span class="field-label">确认新密码 <em>*</em></span>'
      + '        <input id="confirmPassword" type="password" maxlength="50" autocomplete="new-password">'
      + '      </label>'
      + '    </div>'
      + '    <p id="passwordFormError" class="alert alert-error" role="alert" hidden></p>'
      + '    <div class="modal-foot">'
      + '      <button class="btn btn-ghost" type="button" data-password-cancel>取消</button>'
      + '      <button id="passwordSubmitBtn" class="btn btn-primary" type="submit">保存新密码</button>'
      + '    </div>'
      + '  </form>'
      + '</div>';
    document.body.appendChild(modal);

    var form = modal.querySelector('#passwordForm');
    var oldInput = modal.querySelector('#oldPassword');
    var newInput = modal.querySelector('#newPassword');
    var confirmInput = modal.querySelector('#confirmPassword');
    var errorBox = modal.querySelector('#passwordFormError');
    var submitButton = modal.querySelector('#passwordSubmitBtn');
    var closing = false;

    function showError(message, focusInput) {
      errorBox.textContent = message;
      errorBox.hidden = false;
      if (focusInput) {
        focusInput.focus();
      }
    }

    function close() {
      if (closing) {
        return;
      }
      closing = true;
      modal.classList.remove('is-open');
      document.removeEventListener('keydown', onKey);
      setTimeout(function () {
        if (modal.parentNode) {
          modal.parentNode.removeChild(modal);
        }
      }, 180);
    }

    function onKey(event) {
      if (event.key === 'Escape') {
        close();
      }
    }

    Array.prototype.forEach.call(modal.querySelectorAll('[data-password-cancel]'), function (button) {
      button.addEventListener('click', close);
    });
    modal.addEventListener('click', function (event) {
      if (event.target === modal) {
        close();
      }
    });
    document.addEventListener('keydown', onKey);

    form.addEventListener('submit', async function (event) {
      event.preventDefault();
      errorBox.hidden = true;
      errorBox.textContent = '';

      var oldPassword = oldInput.value;
      var newPassword = newInput.value;
      var confirmPassword = confirmInput.value;

      if (!oldPassword) {
        showError('请输入当前密码', oldInput);
        return;
      }
      if (!newPassword) {
        showError('请输入新密码', newInput);
        return;
      }
      if (newPassword.length < 6 || newPassword.length > 50) {
        showError('新密码长度必须在 6 到 50 位之间', newInput);
        return;
      }
      if (newPassword === oldPassword) {
        showError('新密码不能与当前密码相同', newInput);
        return;
      }
      if (confirmPassword !== newPassword) {
        showError('两次输入的新密码不一致', confirmInput);
        return;
      }

      RBAC.setButtonLoading(submitButton, true, '保存中...');
      try {
        await RBAC.api('/api/users/' + encodeURIComponent(user.id) + '/password', {
          method: 'PUT',
          body: { oldPassword: oldPassword, password: newPassword }
        });
        // Password changes revoke every previously issued token, including this one.
        close();
        RBAC.clearAuth();
        window.location.replace(RBAC.loginUrl('password-changed'));
      } catch (e) {
        showError(e.message || '密码修改失败，请稍后重试');
      } finally {
        RBAC.setButtonLoading(submitButton, false);
      }
    });

    setTimeout(function () {
      oldInput.focus();
    }, 80);
  }

  function openModal(id) {
    var modal = el(id);
    if (!modal) {
      return;
    }
    modal.hidden = false;
    requestAnimationFrame(function () {
      modal.classList.add('is-open');
    });
    var focusable = modal.querySelector('input:not([type="hidden"]), select, textarea, button');
    if (focusable) {
      setTimeout(function () {
        focusable.focus();
      }, 80);
    }
  }

  function closeModal(id) {
    var modal = el(id);
    if (!modal) {
      return;
    }
    modal.classList.remove('is-open');
    setTimeout(function () {
      modal.hidden = true;
    }, 180);
  }

  function bindModalClose() {
    Array.prototype.forEach.call(document.querySelectorAll('[data-close]'), function (button) {
      button.addEventListener('click', function () {
        closeModal(button.getAttribute('data-close'));
      });
    });
    Array.prototype.forEach.call(document.querySelectorAll('.modal'), function (modal) {
      modal.addEventListener('click', function (event) {
        if (event.target === modal) {
          closeModal(modal.id);
        }
      });
    });
    document.addEventListener('keydown', function (event) {
      if (event.key !== 'Escape') {
        return;
      }
      var open = document.querySelector('.modal.is-open[data-static-close]');
      if (open) {
        closeModal(open.id);
      }
    });
  }

  window.AdminPage = {
    init: init,
    can: can,
    isSuperAdmin: isSuperAdmin,
    user: function () {
      return currentUser;
    },
    confirm: confirmAction,
    editProfile: editProfile,
    changePassword: changePassword,
    openModal: openModal,
    closeModal: closeModal,
    bindModalClose: bindModalClose,
    escape: RBAC.escapeHtml
  };
})();
