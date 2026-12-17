import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
// Fonts are bundled with the app, so they also work offline.
import '@fontsource-variable/big-shoulders-display';
import '@fontsource-variable/instrument-sans';
import './index.css';
import App from './App';

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>
);
