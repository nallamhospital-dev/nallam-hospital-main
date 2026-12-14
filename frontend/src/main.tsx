import '@fontsource/inter/400.css';
import '@fontsource/inter/500.css';
import '@fontsource/inter/600.css';
import '@fontsource/inter/700.css';
// The demo's own style sheets, in the demo's order (D-029); app.css last.
import './styles/prototype/styles.css';
import './styles/prototype/components.css';
import './styles/prototype/pharmacy.css';
import './styles/prototype/ux.css';
import './styles/prototype/hospital.css';
import './styles/prototype/polish.css';
import './styles/prototype/lab.css';
import './styles/prototype/responsive.css';
import './styles/prototype/lab2.css';
import './styles/prototype/theme.css';
import './styles/prototype/clinical.css';
import './styles/prototype/ui-components.css';
import './styles/app.css';
import './styles/print.css';
import './styles/polish.css';

import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { App } from './app/App';

const container = document.getElementById('root');
if (!container) {
  throw new Error('Root element #root is missing from index.html');
}

createRoot(container).render(
  <StrictMode>
    <App />
  </StrictMode>,
);
