document.addEventListener('DOMContentLoaded', () => {
    document.getElementById('newDate').value = new Date().toISOString().split('T')[0];
    fetch('/api/accounts')
        .then(res => res.json())
        .then(data => {
            if (!data.success) return;
            const select = document.getElementById('newAccount');
            (data.data || []).forEach(acc => {
                const opt = document.createElement('option');
                opt.value = acc.id;
                opt.textContent = `${acc.name}（${acc.currencyCode}）`;
                opt.dataset.currency = acc.currencyCode;
                select.appendChild(opt);
            });
        });
    document.getElementById('submitNewBtn').addEventListener('click', submitNew);
    document.getElementById('newAccount').addEventListener('change', function () {
        const currency = this.options[this.selectedIndex].dataset.currency || 'TWD';
        document.getElementById('newCurrency').value = currency;
        document.getElementById('currencyPrefix').textContent = currency;
    });
    document.getElementById('newCurrency').addEventListener('input', function () {
        document.getElementById('currencyPrefix').textContent = this.value || 'TWD';
    });
});

function submitNew() {
    const txTypeCode      = document.querySelector('input[name="txTypeGroup"]:checked').value;
    const accountId       = document.getElementById('newAccount').value;
    const transactionDate = document.getElementById('newDate').value;
    const totalAmount     = document.getElementById('newAmount').value;
    const currencyCode    = document.getElementById('newCurrency').value;
    const memo            = document.getElementById('newMemo').value;

    if (!accountId) { Swal.fire({ icon: 'warning', title: '請選擇帳戶' }); return; }
    if (!transactionDate) { Swal.fire({ icon: 'warning', title: '請選擇交易日期' }); return; }
    if (!totalAmount || parseFloat(totalAmount) <= 0) { Swal.fire({ icon: 'warning', title: '請輸入有效金額' }); return; }

    fetch('/api/transactions', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
            txTypeCode,
            accountId: parseInt(accountId),
            transactionDate,
            totalAmount: parseFloat(totalAmount),
            currencyCode: currencyCode || 'TWD',
            memo,
            items: []
        })
    })
    .then(res => res.json())
    .then(data => {
        if (data.success) {
            Swal.fire({ icon: 'success', title: '新增成功', showConfirmButton: false, timer: 1200 })
                .then(() => { window.location.href = '/page/transactions'; });
        } else {
            Swal.fire({ icon: 'error', title: '新增失敗', text: data.error?.message || '請稍後再試' });
        }
    })
    .catch(() => Swal.fire({ icon: 'error', title: '網路錯誤' }));
}
