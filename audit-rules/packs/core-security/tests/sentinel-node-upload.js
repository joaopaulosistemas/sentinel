// Casos de teste de sentinel-node-upload.yml
const multer = require('multer');

// ruleid: sentinel-node-multer-sem-limite
const a = multer({ dest: './uploads/' });
// ruleid: sentinel-node-multer-sem-limite
const b = multer({ storage: multer.memoryStorage() });
// ruleid: sentinel-node-multer-sem-limite
const c = multer();

// ok: sentinel-node-multer-sem-limite
const d = multer({ dest: './uploads/', limits: { fileSize: 2 * 1024 * 1024 } });
// ok: sentinel-node-multer-sem-limite
const e = multer({ storage: multer.memoryStorage(), limits: { fileSize: 1e6, files: 1 } });
// ok: sentinel-node-multer-sem-limite
const f = outraBiblioteca({ dest: './x' });
