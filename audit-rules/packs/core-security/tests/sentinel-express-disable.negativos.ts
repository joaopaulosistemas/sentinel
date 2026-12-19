import express from 'express';

// ok: sentinel-node-express-x-powered-by
const app = express();
app.disable('x-powered-by');

export default app;
