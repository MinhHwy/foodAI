const fs = require('node:fs');
const path = require('node:path');
const pkg = require('leaflet/package.json');
if (pkg.version !== '1.9.4') throw Error('Review Leaflet version/license before updating vendor assets.');
const source = path.dirname(require.resolve('leaflet/package.json'));
const target = path.resolve(__dirname, '../vendor/leaflet');
fs.mkdirSync(target, { recursive: true });
for (const name of ['leaflet.js', 'leaflet.js.map', 'leaflet.css'])
    fs.copyFileSync(path.join(source, 'dist', name), path.join(target, name));
fs.cpSync(path.join(source, 'dist/images'), path.join(target, 'images'), { recursive: true });
fs.copyFileSync(path.join(source, 'LICENSE'), path.join(target, 'LICENSE'));
console.log('Vendored Leaflet 1.9.4 assets and license; no remote runtime SDK required.');
