import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import vm from 'node:vm';

const library = await readFile(new URL('../index.js', import.meta.url), 'utf8');
const downloadScript = await readFile(new URL('../../manager/app/src/main/assets/webview/download.js', import.meta.url), 'utf8');
let importId = 0;
async function loadLibrary(bridge) {
  if (bridge) globalThis.ksu = bridge;
  else delete globalThis.ksu;
  return import(`data:text/javascript;base64,${Buffer.from(library).toString('base64')}#${importId++}`);
}

test('old or absent managers expose unavailable capabilities without breaking imports', async () => {
  for (const bridge of [undefined, {}]) {
    const api = await loadLibrary(bridge);
    assert.equal(api.io.support, false);
    assert.equal(api.io.version, 0);
    assert.equal(api.pm.support, false);
    assert.deepEqual(api.pm.listPackages('all'), []);
    assert.deepEqual(api.pm.getPackagesInfo(['missing']), []);
  }
});

test('package facade preserves multiple users and missing package errors', async () => {
  const infos = [
    { packageName: 'sample', uid: 12345, userId: 0 },
    { packageName: 'sample', uid: 1012345, userId: 10 },
    { packageName: 'missing', error: 'Package not found or inaccessible' },
  ];
  const api = await loadLibrary({ pm: () => ({
    version: () => 1,
    listPackages: () => '["sample"]',
    getPackagesInfo: (packages) => {
      assert.deepEqual(JSON.parse(packages), ['sample', 'missing']);
      return JSON.stringify(infos);
    },
  }) });
  assert.equal(api.pm.version, 1);
  assert.deepEqual(api.pm.listPackages('all'), ['sample']);
  assert.deepEqual(api.pm.getPackagesInfo(['sample', 'missing']), infos);
});

test('file facade preserves stream handles, optional arguments and malformed listings', async () => {
  const calls = [];
  const api = await loadLibrary({ io: () => ({
    version: () => 1,
    File: path => ({
      getPath: () => path,
      list: () => 'invalid',
      listFiles: () => '["/data/report"]',
      newOutputStream: (...args) => { calls.push(['new', ...args]); return 'writer'; },
    }),
    FileOutputStream: () => ({
      open: (...args) => { calls.push(['open', ...args]); return 'writer'; },
      write: (...args) => { calls.push(['write', ...args]); return true; },
      close: id => id === 'writer',
    }),
    FileInputStream: () => ({ read: (...args) => { calls.push(['read', ...args]); return 'aGVsbG8='; } }),
  }) });
  const file = api.io.File('/data/report');
  assert.equal(file.getPath(), '/data/report');
  assert.deepEqual(file.list(), []);
  assert.deepEqual(file.listFiles(), ['/data/report']);
  const writer = api.io.FileOutputStream();
  assert.equal(file.newOutputStream(), 'writer');
  assert.equal(writer.open('/data/report', true), 'writer');
  assert.equal(writer.write('writer', 'aGVsbG8='), true);
  assert.equal(api.io.FileInputStream().read('reader', 64), 'aGVsbG8=');
  assert.equal(writer.close('writer'), true);
  assert.deepEqual(calls, [['new'], ['open', '/data/report', true], ['write', 'writer', 'aGVsbG8='], ['read', 'reader', 64]]);
});

function downloads(options = {}) {
  const calls = [];
  const errors = [];
  let clickListener;
  class TestURL extends URL {
    static createObjectURL() { return 'blob:https://mui.kernelsu.org/blob-id'; }
    static revokeObjectURL() {}
  }
  class Anchor {
    constructor(href, download) {
      this.href = href;
      this.download = download;
    }
    click() { calls.push(['originalClick']); }
    hasAttribute(name) { return name === 'download' && this.download !== undefined; }
    closest(selector) { return selector === 'a[download]' && this.hasAttribute('download') ? this : null; }
  }
  class FileReader {
    readAsDataURL(blob) {
      if (options.failRead) {
        queueMicrotask(() => this.onerror());
        return;
      }
      blob.arrayBuffer().then(bytes => {
        this.result = `data:${blob.type};base64,${Buffer.from(bytes).toString('base64')}`;
        this.onload();
      }).catch(error => { this.error = error; this.onerror(); });
    }
  }
  const context = vm.createContext({
    URL: TestURL, Blob, FileReader, HTMLAnchorElement: Anchor, Element: Anchor,
    document: { addEventListener(type, listener) { if (type === 'click') clickListener = listener; } },
    location: { href: 'https://mui.kernelsu.org/index.html', origin: 'https://mui.kernelsu.org' },
    console: { error: (...args) => errors.push(args) },
    setTimeout,
    fetch: options.fetch || (async () => { throw Error('Unexpected fetch'); }),
    ksu_download: {
      startChunkedDownload: (...args) => { calls.push(['start', ...args]); return 'id'; },
      writeDownloadChunk: (id, data) => { calls.push(['chunk', id, Buffer.from(data, 'base64').length]); return !options.failChunk; },
      completeChunkedDownload: id => { calls.push(['complete', id]); return !options.failComplete; },
      cancelChunkedDownload: id => calls.push(['cancel', id]),
      save: (...args) => calls.push(['save', ...args]),
      download: (...args) => calls.push(['download', ...args]),
    },
  });
  context.window = context;
  vm.runInContext(downloadScript, context);
  return { context, calls, errors, Anchor, dispatchClick: event => clickListener(event),
    blobUrl: blob => context.URL.createObjectURL(blob) };
}

test('blob downloads preserve bytes and MIME without relying on internal network hosts', async () => {
  const d = downloads();
  const url = d.blobUrl(new Blob(['hello'], { type: 'text/plain' }));
  await d.context.__ksu_download_url(url, 'report.txt');
  assert.deepEqual(d.calls, [['save', 'aGVsbG8=', 'report.txt', 'text/plain']]);
  assert.equal(d.errors.length, 0);
});

test('large blobs stream bounded chunks and complete once', async () => {
  const d = downloads();
  const size = 10 * 1024 * 1024 + 1;
  const url = d.blobUrl(new Blob([new Uint8Array(size)]));
  await d.context.__ksu_download_url(url, 'large.bin');
  const chunks = d.calls.filter(call => call[0] === 'chunk');
  assert.equal(chunks.reduce((sum, call) => sum + call[2], 0), size);
  assert.ok(chunks.every(call => call[2] <= 512 * 1024));
  assert.deepEqual(d.calls.at(-1), ['complete', 'id']);
  assert.equal(d.errors.length, 0);
});

test('a failed blob chunk cancels the temporary transfer', async () => {
  const d = downloads({ failChunk: true });
  const url = d.blobUrl(new Blob([new Uint8Array(10 * 1024 * 1024 + 1)]));
  await d.context.__ksu_download_url(url, 'large.bin');
  assert.deepEqual(d.calls.at(-1), ['cancel', 'id']);
  assert.equal(d.calls.some(call => call[0] === 'complete'), false);
  assert.equal(d.errors.length, 1);
});

test('the 10 MiB boundary uses the original save API with its own MIME fallback', async () => {
  const d = downloads();
  const size = 10 * 1024 * 1024;
  const url = d.blobUrl(new Blob([new Uint8Array(size)]));
  await d.context.__ksu_download_url(url, 'limit.bin');
  assert.equal(d.calls.length, 1);
  const [method, data, name, mime] = d.calls[0];
  assert.equal(method, 'save');
  assert.equal(Buffer.from(data, 'base64').length, size);
  assert.equal(name, 'limit.bin');
  assert.equal(mime, null);
});

test('reader failures preserve messages and cancel only a started chunked download', async () => {
  const d = downloads({ failRead: true });
  await d.context.__ksu_download_url(d.blobUrl(new Blob(['hello'])), 'small.txt');
  assert.deepEqual(d.calls, []);
  assert.equal(d.errors[0][1].message, 'Failed to read blob');

  const large = new Blob([new Uint8Array(10 * 1024 * 1024 + 1)]);
  await d.context.__ksu_download_url(d.blobUrl(large), 'large.bin');
  assert.deepEqual(d.calls, [['start', 'large.bin', 'application/octet-stream'], ['cancel', 'id']]);
  assert.equal(d.errors[1][1].message, 'Failed to read chunk');
});

test('a failed blob slice is reported asynchronously after starting the transfer', async () => {
  const d = downloads();
  const failure = new Error('Cannot slice blob');
  class UnreadableBlob extends Blob {
    slice() { throw failure; }
  }
  const large = new UnreadableBlob([new Uint8Array(10 * 1024 * 1024 + 1)]);
  const download = d.context.__ksu_download_url(d.blobUrl(large), 'large.bin');
  assert.deepEqual(d.calls, [['start', 'large.bin', 'application/octet-stream']]);
  await download;
  assert.deepEqual(d.calls.at(-1), ['cancel', 'id']);
  assert.equal(d.errors[0][1], failure);
});

test('a failed chunk completion cancels after the final byte is written', async () => {
  const d = downloads({ failComplete: true });
  const large = new Blob([new Uint8Array(10 * 1024 * 1024 + 1)]);
  await d.context.__ksu_download_url(d.blobUrl(large), 'large.bin');
  assert.deepEqual(d.calls.slice(-3), [['chunk', 'id', 1], ['complete', 'id'], ['cancel', 'id']]);
  assert.equal(d.errors[0][1].message, 'Failed to complete download');
});

test('both anchor paths share download handling and leave regular clicks alone', async () => {
  const d = downloads({ fetch: async (url, options) => {
    assert.equal(url, 'https://mui.kernelsu.org/missing.txt');
    assert.equal(options.credentials, 'include');
    return { ok: false, status: 404 };
  } });
  const regular = new d.Anchor('https://example.com/page');
  regular.click();
  d.dispatchClick({ target: regular, preventDefault() { assert.fail('regular click intercepted'); } });
  const anchor = new d.Anchor('/missing.txt', '');
  assert.equal(anchor.click(), undefined);
  let prevented = false;
  d.dispatchClick({ target: anchor, preventDefault() { prevented = true; } });
  assert.equal(prevented, true);
  await new Promise(resolve => setImmediate(resolve));
  assert.deepEqual(d.calls, [['originalClick']]);
  assert.deepEqual(d.errors.map(([label, error]) => [label, error.message]), [
    ['KernelSU download failed', 'Download failed: HTTP 404'],
    ['KernelSU download failed', 'Download failed: HTTP 404'],
  ]);
});

test('external URLs use Android downloads while module fetch failures never save error pages', async () => {
  const d = downloads({ fetch: async () => ({ ok: false, status: 404 }) });
  await d.context.__ksu_download_url('https://example.com/report.txt', 'report.txt');
  assert.deepEqual(d.calls, [['download', 'https://example.com/report.txt', 'report.txt', null]]);
  await d.context.__ksu_download_url('https://mui.kernelsu.org/missing.txt', 'missing.txt');
  assert.equal(d.calls.length, 1);
  assert.equal(d.errors.length, 1);
});
