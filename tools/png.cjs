'use strict';
/**
 * 零依赖 PNG 编解码（8-bit，非隔行）。
 * 只用 Node 内置 zlib —— 离线美术管线不能依赖 npm 安装。
 *
 * 支持解码：色型 0/2/3/4/6（灰度、RGB、调色板、灰度+A、RGBA），位深 8。
 * 本工程自己的贴图一律用 encode() 写成 RGBA8，保证往返无损。
 */
const zlib = require('zlib');
const fs = require('fs');

const CRC_TABLE = (() => {
    const table = new Int32Array(256);
    for (let n = 0; n < 256; n++) {
        let c = n;
        for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
        table[n] = c;
    }
    return table;
})();

function crc32(buf) {
    let c = 0xffffffff;
    for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
    return (c ^ 0xffffffff) >>> 0;
}

function chunk(type, data) {
    const out = Buffer.alloc(8 + data.length + 4);
    out.writeUInt32BE(data.length, 0);
    out.write(type, 4, 'ascii');
    data.copy(out, 8);
    const crcInput = Buffer.concat([Buffer.from(type, 'ascii'), data]);
    out.writeUInt32BE(crc32(crcInput), 8 + data.length);
    return out;
}

/** @returns {{width:number,height:number,data:Buffer}} RGBA8 */
function decodePNG(file) {
    const buf = fs.readFileSync(file);
    if (buf.readUInt32BE(0) !== 0x89504e47) throw new Error('not a PNG: ' + file);
    let pos = 8;
    let width = 0, height = 0, bitDepth = 8, colorType = 6, interlace = 0;
    let palette = null, trns = null;
    const idat = [];
    while (pos + 8 <= buf.length) {
        const len = buf.readUInt32BE(pos);
        const type = buf.toString('ascii', pos + 4, pos + 8);
        const data = buf.subarray(pos + 8, pos + 8 + len);
        if (type === 'IHDR') {
            width = data.readUInt32BE(0);
            height = data.readUInt32BE(4);
            bitDepth = data[8];
            colorType = data[9];
            interlace = data[12];
        } else if (type === 'PLTE') palette = Buffer.from(data);
        else if (type === 'tRNS') trns = Buffer.from(data);
        else if (type === 'IDAT') idat.push(Buffer.from(data));
        else if (type === 'IEND') break;
        pos += 12 + len;
    }
    if (bitDepth !== 8) throw new Error(`unsupported bit depth ${bitDepth} in ${file}`);
    if (interlace !== 0) throw new Error('interlaced PNG unsupported: ' + file);

    const channels = { 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 }[colorType];
    if (!channels) throw new Error('unsupported color type ' + colorType);
    const raw = zlib.inflateSync(Buffer.concat(idat));
    const stride = width * channels;
    const img = Buffer.alloc(height * stride);
    let rp = 0;
    for (let y = 0; y < height; y++) {
        const filter = raw[rp++];
        const line = raw.subarray(rp, rp + stride);
        rp += stride;
        const cur = img.subarray(y * stride, (y + 1) * stride);
        const prev = y > 0 ? img.subarray((y - 1) * stride, y * stride) : null;
        for (let x = 0; x < stride; x++) {
            const a = x >= channels ? cur[x - channels] : 0;
            const b = prev ? prev[x] : 0;
            const c = prev && x >= channels ? prev[x - channels] : 0;
            let v = line[x];
            switch (filter) {
                case 0: break;
                case 1: v = (v + a) & 0xff; break;
                case 2: v = (v + b) & 0xff; break;
                case 3: v = (v + ((a + b) >> 1)) & 0xff; break;
                case 4: {
                    const p = a + b - c;
                    const pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c);
                    const pr = pa <= pb && pa <= pc ? a : (pb <= pc ? b : c);
                    v = (v + pr) & 0xff;
                    break;
                }
                default: throw new Error('bad filter ' + filter);
            }
            cur[x] = v;
        }
    }

    const out = Buffer.alloc(width * height * 4);
    for (let i = 0; i < width * height; i++) {
        let r, g, b, a = 255;
        if (colorType === 0) { r = g = b = img[i]; }
        else if (colorType === 2) { r = img[i * 3]; g = img[i * 3 + 1]; b = img[i * 3 + 2]; }
        else if (colorType === 4) { r = g = b = img[i * 2]; a = img[i * 2 + 1]; }
        else if (colorType === 6) { r = img[i * 4]; g = img[i * 4 + 1]; b = img[i * 4 + 2]; a = img[i * 4 + 3]; }
        else {
            const idx = img[i];
            r = palette[idx * 3]; g = palette[idx * 3 + 1]; b = palette[idx * 3 + 2];
            if (trns && idx < trns.length) a = trns[idx];
        }
        out[i * 4] = r; out[i * 4 + 1] = g; out[i * 4 + 2] = b; out[i * 4 + 3] = a;
    }
    return { width, height, data: out };
}

/** @param {{width:number,height:number,data:Buffer}} img RGBA8 */
function encodePNG(img) {
    const { width, height, data } = img;
    const stride = width * 4;
    const raw = Buffer.alloc(height * (stride + 1));
    for (let y = 0; y < height; y++) {
        raw[y * (stride + 1)] = 0;
        data.copy(raw, y * (stride + 1) + 1, y * stride, (y + 1) * stride);
    }
    const ihdr = Buffer.alloc(13);
    ihdr.writeUInt32BE(width, 0);
    ihdr.writeUInt32BE(height, 4);
    ihdr[8] = 8; ihdr[9] = 6; ihdr[10] = 0; ihdr[11] = 0; ihdr[12] = 0;
    return Buffer.concat([
        Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
        chunk('IHDR', ihdr),
        chunk('IDAT', zlib.deflateSync(raw, { level: 9 })),
        chunk('IEND', Buffer.alloc(0)),
    ]);
}

function newImage(width, height, fill = [0, 0, 0, 0]) {
    const data = Buffer.alloc(width * height * 4);
    for (let i = 0; i < width * height; i++) {
        data[i * 4] = fill[0]; data[i * 4 + 1] = fill[1]; data[i * 4 + 2] = fill[2]; data[i * 4 + 3] = fill[3];
    }
    return { width, height, data };
}

function getPixel(img, x, y) {
    if (x < 0 || y < 0 || x >= img.width || y >= img.height) return [0, 0, 0, 0];
    const i = (y * img.width + x) * 4;
    return [img.data[i], img.data[i + 1], img.data[i + 2], img.data[i + 3]];
}

function setPixel(img, x, y, rgba) {
    if (x < 0 || y < 0 || x >= img.width || y >= img.height) return;
    const i = (y * img.width + x) * 4;
    img.data[i] = rgba[0]; img.data[i + 1] = rgba[1]; img.data[i + 2] = rgba[2];
    img.data[i + 3] = rgba.length > 3 ? rgba[3] : 255;
}

function savePNG(file, img) {
    fs.writeFileSync(file, encodePNG(img));
}

module.exports = { decodePNG, encodePNG, newImage, getPixel, setPixel, savePNG, crc32 };
