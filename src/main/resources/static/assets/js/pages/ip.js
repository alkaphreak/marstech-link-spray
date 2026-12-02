// The API returns IPv6 expanded, ICE compressed: the URL parser normalizes both the same way
const canonical = ip => ip.includes(':') ? new URL('https://[' + ip + ']').hostname.slice(1, -1) : ip;

/** Public addresses (STUN-derived) and local interface addresses, mDNS-obfuscated ones left out. */
function webrtcAddresses() {
    return new Promise(resolve => {
        const found = {public: new Set(), local: new Set()};
        const pc = new RTCPeerConnection({iceServers: [{urls: 'stun:stun.cloudflare.com:3478'}]});
        const done = () => {
            pc.close();
            resolve({public: [...found.public], local: [...found.local]});
        };
        pc.onicecandidate = e => {
            if (!e.candidate) {
                done();
            } else if (e.candidate.address && !e.candidate.address.endsWith('.local')) {
                const kind = e.candidate.type === 'host' ? found.local : found.public;
                kind.add(canonical(e.candidate.address));
            }
        };
        pc.createDataChannel('probe');
        void pc.createOffer().then(offer => pc.setLocalDescription(offer));
        setTimeout(done, 5000);
    });
}

async function checkWebrtc() {
    const result = document.getElementById('webrtcResult');
    result.classList.remove('d-none');
    if (typeof RTCPeerConnection === 'undefined') {
        result.textContent = 'WebRTC is disabled in this browser: no leak possible.';
        return;
    }
    result.textContent = 'Checking...';
    const addresses = await webrtcAddresses();
    const others = addresses.public.filter(a => a !== httpIp());
    let verdict;
    if (others.length > 0) {
        verdict = 'WebRTC exposes another public address: ' + others.join(', ')
            + '. Behind a VPN, WebRTC bypasses the tunnel.';
    } else if (addresses.public.length > 0) {
        verdict = 'WebRTC exposes only the public address above: no leak.';
    } else {
        verdict = 'No public address exposed over WebRTC.';
    }
    if (addresses.local.length > 0) {
        verdict += ' Local network addresses visible to sites: ' + addresses.local.join(', ') + '.';
    }
    result.textContent = verdict;
}

// The caller's address over HTTP: rendered with the page, and replaced by "My IP" (htmx out-of-band swap, MLS-289),
// so it is read at click time and the listener is delegated (the button element itself is replaced)
function httpIp() {
    const address = document.getElementById('webrtcCheck').dataset.httpIp;
    return address ? canonical(address) : null;
}

document.addEventListener('click', e => {
    if (e.target.closest('#webrtcCheck')) void checkWebrtc();
});
