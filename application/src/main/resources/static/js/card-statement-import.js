// 信用卡 PDF 帳單：一次多份、逐份上傳（OCR 一次處理一份）、預覽可改店名與分類、確認匯入。
(function () {
    const files = [];      // { name, jobId, status, message, records, open }
    let categories = [];   // { id, name }

    document.addEventListener('DOMContentLoaded', () => {
        const btn = document.getElementById('stmtUploadBtn');
        if (!btn) return;
        loadCards();
        loadCategories();
        btn.addEventListener('click', startUpload);
        document.getElementById('stmtConfirmAllBtn').addEventListener('click', confirmAll);
    });

    function el(tag, attrs, ...children) {
        const e = document.createElement(tag);
        Object.entries(attrs || {}).forEach(([k, v]) => {
            if (k === 'class') e.className = v; else if (k === 'text') e.textContent = v; else e.setAttribute(k, v);
        });
        children.forEach(c => e.appendChild(c));
        return e;
    }

    function loadCards() {
        fetch('/api/cards').then(r => r.json()).then(d => {
            const sel = document.getElementById('stmtCardSelect');
            (d.data || []).forEach(c => {
                const label = `${c.name}${c.cardNumberLast4 ? '（' + c.cardNumberLast4 + '）' : ''}`;
                sel.appendChild(el('option', { value: c.id, text: label }));
            });
        });
    }

    function loadCategories() {
        fetch('/api/categories').then(r => r.json()).then(d => { categories = d.data || []; });
    }

    async function startUpload() {
        const cardId = document.getElementById('stmtCardSelect').value;
        const input = document.getElementById('stmtFiles');
        if (!cardId) { Swal.fire({ icon: 'warning', title: '請選擇信用卡' }); return; }
        if (!input.files.length) { Swal.fire({ icon: 'warning', title: '請先選擇 PDF 檔' }); return; }

        const btn = document.getElementById('stmtUploadBtn');
        btn.disabled = true;
        files.length = 0;
        document.getElementById('stmtResultWrap').classList.remove('d-none');
        const picked = Array.from(input.files);
        picked.forEach(f => files.push({ name: f.name, status: 'WAITING', message: '等待中' }));
        render();

        for (let i = 0; i < picked.length; i++) {
            const item = files[i];
            item.status = 'RUNNING';
            item.message = '解析中…';
            render();
            try {
                if (picked[i].size > 10 * 1024 * 1024) throw new Error('檔案超過 10MB');
                const fd = new FormData();
                fd.append('file', picked[i]);
                fd.append('creditCardId', cardId);
                const res = await fetch('/api/import/card-statement', { method: 'POST', body: fd });
                const data = await res.json();
                if (!data.success) throw new Error(data.error?.message || '上傳失敗');
                item.jobId = data.data.jobId;
                if (data.data.status === 'COMPLETED') {
                    const prev = await fetch(`/api/import/jobs/${item.jobId}/preview`).then(r => r.json());
                    item.records = prev.data || [];
                    item.status = 'OK';
                    item.message = '可匯入';
                } else {
                    item.status = 'FAILED';
                    item.message = '帳單總額核對不符，未匯入（請確認 PDF 是否完整）';
                }
            } catch (e) {
                item.status = 'FAILED';
                item.message = e.message || '失敗';
            }
            render();
        }
        btn.disabled = false;
    }

    function render() {
        const tbody = document.getElementById('stmtFileRows');
        tbody.replaceChildren();
        files.forEach((f, idx) => {
            const badge = { OK: 'success', FAILED: 'danger', RUNNING: 'primary', WAITING: 'secondary', DONE: 'info' }[f.status] || 'secondary';
            const action = el('td');
            if (f.status === 'OK') {
                const view = el('button', { type: 'button', class: 'btn btn-outline-primary btn-sm me-1', text: f.open ? '收合' : '預覽／修改' });
                view.addEventListener('click', () => { f.open = !f.open; render(); });
                const ok = el('button', { type: 'button', class: 'btn btn-success btn-sm', text: '確認匯入' });
                ok.addEventListener('click', () => confirmOne(idx));
                action.append(view, ok);
            }
            tbody.appendChild(el('tr', {},
                el('td', { text: f.name }),
                el('td', {}, el('span', { class: 'badge bg-' + badge, text: f.message })),
                el('td', { text: f.records ? String(f.records.length) : '' }),
                action));
            if (f.open && f.records) tbody.appendChild(previewRow(f));
        });
        document.getElementById('stmtConfirmAllBtn').disabled = !files.some(f => f.status === 'OK');
    }

    function previewRow(f) {
        const table = el('table', { class: 'table table-sm table-bordered mb-0' },
            el('thead', {}, el('tr', {},
                ...['消費日', '店名（可修改）', '金額', '類型', '分類'].map(t => el('th', { text: t })))));
        const body = el('tbody');
        f.records.forEach(r => {
            const name = el('input', { class: 'form-control form-control-sm', value: r.description || '' });
            const cat = el('select', { class: 'form-select form-select-sm' });
            categories.forEach(c => {
                const o = el('option', { value: c.id, text: c.name });
                if (c.id === r.categoryId) o.selected = true;
                cat.appendChild(o);
            });
            const save = () => saveRecord(f, r, name.value, cat.value ? Number(cat.value) : null, name);
            name.addEventListener('change', save);
            cat.addEventListener('change', save);
            const catCell = r.lineType === 'PAYMENT' ? el('td', { text: '（繳款不分類）' }) : el('td', {}, cat);
            body.appendChild(el('tr', {},
                el('td', { text: r.transactionDate || '' }),
                el('td', {}, name),
                el('td', { class: 'text-end', text: Number(r.amount).toLocaleString('zh-TW') }),
                el('td', { text: typeLabel(r.lineType) }),
                catCell));
        });
        table.appendChild(body);
        return el('tr', {}, el('td', { colspan: '4' }, table));
    }

    function typeLabel(t) {
        return { EXPENSE: '消費', REFUND: '退款', PAYMENT: '繳款（不算支出）', FEE: '手續費' }[t] || '';
    }

    function saveRecord(f, r, description, categoryId, nameInput) {
        fetch(`/api/import/jobs/${f.jobId}/records/${r.recordId}`, {
            method: 'PATCH',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ description, categoryId })
        }).then(res => res.json()).then(d => {
            if (!d.success) {
                Swal.fire({ icon: 'error', title: '修改失敗', text: d.error?.message || '請確認店名不是空白' });
                nameInput.value = r.description || '';
                return;
            }
            r.description = description.trim();
            r.categoryId = categoryId;
        });
    }

    async function confirmOne(idx) {
        const f = files[idx];
        const res = await fetch(`/api/import/jobs/${f.jobId}/confirm`, { method: 'POST' });
        const d = await res.json();
        if (d.success) {
            f.status = 'DONE';
            f.open = false;
            f.message = `已匯入 ${d.data.importedCount} 筆` + (d.data.skippedCount ? `，${d.data.skippedCount} 筆重複跳過` : '');
        } else {
            Swal.fire({ icon: 'error', title: f.name + ' 匯入失敗', text: d.error?.message || '請稍後再試' });
        }
        render();
    }

    async function confirmAll() {
        // 依帳單順序逐份確認，避免同時寫同一張卡
        for (let i = 0; i < files.length; i++) {
            if (files[i].status === 'OK') await confirmOne(i);
        }
    }
})();
