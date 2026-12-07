(function () {
  'use strict';

  var RBAC = window.RBAC;
  var AdminPage = window.AdminPage;

  var state = {
    page: 0,
    size: 10,
    username: '',
    success: '',
    items: [],
    pageData: null
  };

  function el(id) {
    return document.getElementById(id);
  }

  document.addEventListener('DOMContentLoaded', function () {
    AdminPage.init({ permission: 'login-log:view' }).then(function (user) {
      if (!user || !AdminPage.can('login-log:view')) {
        return;
      }
      init();
    });
  });

  function init() {
    bindEvents();
    loadList();
  }

  function bindEvents() {
    el('filterForm').addEventListener('submit', function (event) {
      event.preventDefault();
      state.username = el('usernameFilter').value.trim();
      state.success = el('successFilter').value;
      state.page = 0;
      loadList();
    });
    el('resetFilterBtn').addEventListener('click', function () {
      el('usernameFilter').value = '';
      el('successFilter').value = '';
      state.username = '';
      state.success = '';
      state.page = 0;
      loadList();
    });
    el('refreshBtn').addEventListener('click', loadList);
    el('pageSize').addEventListener('change', function () {
      state.size = Number(el('pageSize').value) || 10;
      state.page = 0;
      loadList();
    });
    el('firstPageBtn').addEventListener('click', function () {
      goPage(0);
    });
    el('prevPageBtn').addEventListener('click', function () {
      goPage(state.page - 1);
    });
    el('nextPageBtn').addEventListener('click', function () {
      goPage(state.page + 1);
    });
    el('lastPageBtn').addEventListener('click', function () {
      goPage(state.pageData ? state.pageData.totalPages - 1 : 0);
    });
  }

  async function loadList() {
    el('listSummary').textContent = '加载中...';
    var query = new URLSearchParams();
    query.set('page', String(state.page));
    query.set('size', String(state.size));
    if (state.username) {
      query.set('username', state.username);
    }
    if (state.success !== '') {
      query.set('success', state.success);
    }

    try {
      var result = await RBAC.api('/api/login-logs?' + query.toString());
      state.pageData = result || { items: [], totalElements: 0, totalPages: 0 };
      state.items = Array.isArray(result.items) ? result.items : [];
      if (state.items.length === 0 && state.page > 0 && state.pageData.totalElements > 0) {
        state.page -= 1;
        return loadList();
      }
      renderTable();
      renderPager();
    } catch (e) {
      state.items = [];
      state.pageData = null;
      renderError(e.message);
      renderPager();
    }
  }

  function renderTable() {
    var body = el('loginLogTableBody');
    if (state.items.length === 0) {
      body.innerHTML = '<tr><td colspan="8"><div class="table-state table-empty"><strong>暂无登录记录</strong><span>成功和失败的登录尝试都会记录在这里。</span></div></td></tr>';
      el('listSummary').textContent = '共 0 条登录记录';
      return;
    }

    body.innerHTML = state.items.map(function (log) {
      return '<tr>'
        + '<td class="muted-value">' + RBAC.formatDateTime(log.loginTime) + '</td>'
        + '<td><span class="code-pill">' + RBAC.escapeHtml(log.username) + '</span></td>'
        + '<td>' + (log.userId ? '#' + log.userId : '<span class="muted-value">未知</span>') + '</td>'
        + '<td class="muted-value">' + (log.orgId ? '#' + log.orgId : '\u2014') + '</td>'
        + '<td class="muted-value">' + RBAC.escapeHtml(log.ip || '\u2014') + '</td>'
        + '<td class="muted-value">' + RBAC.escapeHtml(RBAC.shortText(log.userAgent || '\u2014', 46)) + '</td>'
        + '<td>' + resultBadge(log.success) + '</td>'
        + '<td class="muted-value">' + RBAC.escapeHtml(log.failureReason || '\u2014') + '</td>'
        + '</tr>';
    }).join('');

    var total = state.pageData ? state.pageData.totalElements : state.items.length;
    el('listSummary').textContent = '共 ' + total + ' 条登录记录'
      + (state.username ? '，用户名：' + state.username : '')
      + (state.success !== '' ? '，结果：' + (state.success === 'true' ? '成功' : '失败') : '');
  }

  function resultBadge(success) {
    return success
      ? '<span class="status-badge status-activated">成功</span>'
      : '<span class="status-badge status-disabled">失败</span>';
  }

  function renderError(message) {
    el('loginLogTableBody').innerHTML = '<tr><td colspan="8"><div class="table-state table-empty"><strong>加载失败</strong><span>'
      + RBAC.escapeHtml(message) + '</span><button class="btn btn-ghost btn-sm" type="button" onclick="location.reload()">重新加载</button></div></td></tr>';
    el('listSummary').textContent = '加载失败';
  }

  function renderPager() {
    var data = state.pageData || { totalElements: 0, totalPages: 0 };
    var totalPages = data.totalPages || 0;
    el('pageInfo').textContent = '共 ' + data.totalElements + ' 条登录记录';
    el('pageNumber').textContent = totalPages === 0 ? '0 / 0' : (state.page + 1) + ' / ' + totalPages;
    el('firstPageBtn').disabled = state.page <= 0;
    el('prevPageBtn').disabled = state.page <= 0;
    el('nextPageBtn').disabled = totalPages === 0 || state.page >= totalPages - 1;
    el('lastPageBtn').disabled = totalPages === 0 || state.page >= totalPages - 1;
  }

  function goPage(page) {
    var totalPages = state.pageData ? state.pageData.totalPages : 0;
    if (page < 0 || (totalPages > 0 && page >= totalPages) || (!state.pageData && page > 0)) {
      return;
    }
    state.page = page;
    loadList();
  }
})();
