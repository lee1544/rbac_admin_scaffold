(function () {
  'use strict';

  var RBAC = window.RBAC;
  var AdminPage = window.AdminPage;

  var state = {
    page: 0,
    size: 10,
    module: '',
    action: '',
    username: '',
    items: [],
    pageData: null
  };

  function el(id) {
    return document.getElementById(id);
  }

  document.addEventListener('DOMContentLoaded', function () {
    AdminPage.init({ permission: 'audit-log:view' }).then(function (user) {
      if (!user || !AdminPage.can('audit-log:view')) {
        return;
      }
      init();
    });
  });

  function init() {
    AdminPage.bindModalClose();
    bindEvents();
    loadList();
  }

  function bindEvents() {
    el('filterForm').addEventListener('submit', function (event) {
      event.preventDefault();
      state.module = el('moduleFilter').value.trim();
      state.action = el('actionFilter').value.trim();
      state.username = el('usernameFilter').value.trim();
      state.page = 0;
      loadList();
    });
    el('resetFilterBtn').addEventListener('click', function () {
      el('moduleFilter').value = '';
      el('actionFilter').value = '';
      el('usernameFilter').value = '';
      state.module = '';
      state.action = '';
      state.username = '';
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
    el('auditLogTableBody').addEventListener('click', function (event) {
      var button = event.target.closest('[data-action="detail"]');
      if (!button) {
        return;
      }
      var id = Number(button.getAttribute('data-id'));
      var record = state.items.filter(function (item) {
        return Number(item.id) === id;
      })[0];
      if (record) {
        openDetail(record);
      }
    });
  }

  async function loadList() {
    el('listSummary').textContent = '加载中...';
    var query = new URLSearchParams();
    query.set('page', String(state.page));
    query.set('size', String(state.size));
    if (state.module) {
      query.set('module', state.module);
    }
    if (state.action) {
      query.set('action', state.action);
    }
    if (state.username) {
      query.set('username', state.username);
    }

    try {
      var result = await RBAC.api('/api/audit-logs?' + query.toString());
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
    var body = el('auditLogTableBody');
    if (state.items.length === 0) {
      body.innerHTML = '<tr><td colspan="9"><div class="table-state table-empty"><strong>暂无审计记录</strong><span>关键写操作执行后会记录在这里。</span></div></td></tr>';
      el('listSummary').textContent = '共 0 条审计记录';
      return;
    }

    body.innerHTML = state.items.map(function (log) {
      return '<tr>'
        + '<td class="muted-value">' + RBAC.formatDateTime(log.createTime) + '</td>'
        + '<td><span class="code-pill">' + RBAC.escapeHtml(log.username || '\u2014') + '</span></td>'
        + '<td><span class="role-badge">' + RBAC.escapeHtml(log.module) + '</span></td>'
        + '<td><strong>' + RBAC.escapeHtml(log.action) + '</strong></td>'
        + '<td class="muted-value">'
        + RBAC.escapeHtml((log.httpMethod || '') + ' ' + (log.requestUri || ''))
        + '</td>'
        + '<td class="muted-value">' + RBAC.escapeHtml(log.ip || '\u2014') + '</td>'
        + '<td class="muted-value">' + Number(log.durationMs || 0) + ' ms</td>'
        + '<td>' + resultBadge(log.success, log.errorMessage) + '</td>'
        + '<td class="td-actions"><div class="row-actions">'
        + '<button class="mini-btn" type="button" data-action="detail" data-id="' + log.id + '">详情</button>'
        + '</div></td>'
        + '</tr>';
    }).join('');

    var total = state.pageData ? state.pageData.totalElements : state.items.length;
    el('listSummary').textContent = '共 ' + total + ' 条审计记录'
      + (state.module ? '，模块：' + state.module : '')
      + (state.action ? '，操作：' + state.action : '');
  }

  function resultBadge(success, errorMessage) {
    if (success) {
      return '<span class="status-badge status-activated">成功</span>';
    }
    return '<span class="status-badge status-disabled" title="'
      + RBAC.escapeHtml(errorMessage || '') + '">失败</span>';
  }

  function renderError(message) {
    el('auditLogTableBody').innerHTML = '<tr><td colspan="9"><div class="table-state table-empty"><strong>加载失败</strong><span>'
      + RBAC.escapeHtml(message) + '</span><button class="btn btn-ghost btn-sm" type="button" onclick="location.reload()">重新加载</button></div></td></tr>';
    el('listSummary').textContent = '加载失败';
  }

  function renderPager() {
    var data = state.pageData || { totalElements: 0, totalPages: 0 };
    var totalPages = data.totalPages || 0;
    el('pageInfo').textContent = '共 ' + data.totalElements + ' 条审计记录';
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

  function openDetail(record) {
    el('auditDetailHint').textContent = (record.module || '') + ' / ' + (record.action || '');
    var body = el('auditDetailBody');
    var rows = [
      ['操作人', (record.username || '\u2014') + (record.userId ? '（#' + record.userId + '）' : '')],
      ['组织', record.orgId ? '#' + record.orgId : '\u2014'],
      ['时间', RBAC.formatDateTime(record.createTime)],
      ['结果', record.success ? '成功' : '失败'],
      ['IP', record.ip || '\u2014'],
      ['耗时', Number(record.durationMs || 0) + ' ms'],
      ['请求方法', record.httpMethod || '\u2014'],
      ['请求路径', record.requestUri || '\u2014'],
      ['客户端', record.userAgent || '\u2014'],
      ['错误信息', record.errorMessage || '\u2014'],
      ['请求参数', record.requestParams || '\u2014']
    ];
    body.innerHTML = rows.map(function (row) {
      var full = row[0] === '请求参数' || row[0] === '客户端' || row[0] === '错误信息';
      return '<div class="detail-item' + (full ? ' detail-item-full' : '') + '">'
        + '<span class="detail-label">' + RBAC.escapeHtml(row[0]) + '</span>'
        + '<span class="detail-value">' + RBAC.escapeHtml(row[1]) + '</span>'
        + '</div>';
    }).join('');
    AdminPage.openModal('auditDetailModal');
  }
})();
