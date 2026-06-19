import { createApp } from './app.mjs';
import { config } from './config.mjs';

const app = createApp();

app.listen(config.port, () => {
  console.log(`Photo booth backend listening on port ${config.port}`);
});

