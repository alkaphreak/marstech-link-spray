// Results come from GET /sleep/results through htmx (MLS-289), which also sets the shareable /sleep link
// in the address bar; only the Copy link button, re-rendered with each result, is handled here.
const sleepAlert = document.getElementById('sleepAlert');

function showSleepAlert(message, type) {
    const div = document.createElement('div');
    div.className = 'alert alert-' + type;
    div.textContent = message;
    sleepAlert.replaceChildren(div);
}

document.addEventListener('click', async event => {
    if (!event.target.closest('#sleepCopyBtn')) return;
    try {
        await navigator.clipboard.writeText(location.href);
        showSleepAlert('Link copied to clipboard', 'success');
    } catch {
        showSleepAlert('Copy failed', 'warning');
    }
});
