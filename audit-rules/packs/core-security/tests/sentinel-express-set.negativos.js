const express = require('express');

// ok: sentinel-node-express-x-powered-by
var servidor = express();
servidor.set('x-powered-by', false);

// ok: sentinel-node-express-x-powered-by
const rotas = express.Router();
module.exports = servidor;
