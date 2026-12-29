// Isolated DOM transport fixture. Run with Node.js 22+ without a server or account.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';

const source = new URL('../app/src/main/java/com/f2p/neron/classes/ChatBridge.java', import.meta.url);
const script = new vm.Script(readFileSync(source, 'utf8').match(/String SCRIPT = """([\s\S]*?)"""/)[1]);

function page({ main = true, supported = true } = {}) {
    const messages = [];
    const events = new EventTarget();
    const window = {
        CustomEvent,
        HTMLInputElement: class {},
        navigator: { userActivation: { isActive: true }, mediaDevices: { getUserMedia: value => value } },
        document: new EventTarget(),
        addEventListener: events.addEventListener.bind(events),
        dispatchEvent: events.dispatchEvent.bind(events)
    };
    window.window = window;
    window.top = main ? window : {};
    if (supported) window.neronChat = { postMessage: value => messages.push(value) };
    script.runInContext(vm.createContext(window));
    return { window, messages };
}

test('a frame or unsupported provider never installs the Android adapter', () => {
    for (const { window, messages } of [page({ main: false }), page({ supported: false })]) {
        assert.equal(window.listener, undefined);
        window.dispatchEvent(new CustomEvent('WebApp', { detail: { action: 'proposeTorchOn' } }));
        assert.deepEqual(messages, []);
    }
});

test('early requests wait for this document and replies go to the chat buffer', () => {
    const { window, messages } = page();
    assert.equal(typeof window.listener.receiveMessage, 'function');
    vm.runInContext(
        'window.__neronNativeQueue = []; window.addEventListener(NativeApp, e => window.__neronNativeQueue.push(e.detail));',
        window
    );
    window.dispatchEvent(new CustomEvent('WebApp', { detail: { action: 'getSystemInfo' } }));
    assert.deepEqual(messages, []);
    window.neronChat.onmessage({ data: 'ready' });
    assert.deepEqual(messages, ['{"action":"getSystemInfo"}']);
    window.listener.receiveMessage('{"action":"proposeTorchOn"}');
    assert.equal(messages[1], '{"action":"proposeTorchOn"}');
    window.neronChat.onmessage({ data: '{"proposal":"shown"}' });
    assert.equal(window.__neronNativeQueue[0].proposal, 'shown');
});

test('the media adapter signals only an active user gesture in a ready document', () => {
    const { window, messages } = page();
    window.navigator.mediaDevices.getUserMedia({ audio: true });
    window.neronChat.onmessage({ data: 'ready' });
    window.navigator.userActivation.isActive = false;
    window.navigator.mediaDevices.getUserMedia({ audio: true });
    assert.deepEqual(messages, []);
    window.navigator.userActivation.isActive = true;
    window.navigator.mediaDevices.getUserMedia({ audio: true });
    assert.deepEqual(messages, ['input:media']);
});
