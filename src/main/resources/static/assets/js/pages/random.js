// The value comes from GET /random/results through htmx (MLS-289); only the Copy button is handled here.
// The value input is re-rendered with each result: look it up at click time.
document.getElementById('copyBtn').addEventListener('click', async () => {
    const alert = document.getElementById('randomCopyAlert');
    alert.replaceChildren();
    try {
        await navigator.clipboard.writeText(document.getElementById('randomFormValue').value || '');
        appendAlert('Copied to clipboard', 'success', alert);
    } catch {
        appendAlert('Copy failed', 'warning', alert);
    }
});
