const express = require('express');
const helmet = require('helmet');

// ok: sentinel-node-express-x-powered-by
const app = express();
app.use(helmet());

module.exports = app;
