// The OCR request itself is htmx (POST /ocr/results, MLS-289).

// A file past the upload limit is refused before sending: the browser's own form validation blocks the submit.
// Sent anyway, a much bigger body makes Tomcat reset the connection, and htmx then shows nothing.
const fileInput = document.getElementById('ocrFile');
fileInput.addEventListener('change', () => {
    const max = Number(fileInput.dataset.maxBytes);
    const file = fileInput.files[0];
    fileInput.setCustomValidity(file && max && file.size > max
        ? 'The file is larger than ' + Math.round(max / 1024 / 1024) + ' MB' : '');
    fileInput.reportValidity();
});

// Delegated: the copy button is part of the swapped result fragment.
document.addEventListener('click', e => {
    if (e.target.closest('#ocrCopy')) {
        void navigator.clipboard.writeText(document.getElementById('ocrText').value);
    }
});
