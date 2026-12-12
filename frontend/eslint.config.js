import { readdirSync } from 'node:fs';
import js from '@eslint/js';
import importX from 'eslint-plugin-import-x';
import reactHooks from 'eslint-plugin-react-hooks';
import reactRefresh from 'eslint-plugin-react-refresh';
import globals from 'globals';
import tseslint from 'typescript-eslint';

// docs/ai/04: a feature imports from shared/ only, never from another feature.
const features = readdirSync(new URL('./src/features', import.meta.url), { withFileTypes: true })
  .filter((entry) => entry.isDirectory())
  .map((entry) => entry.name);

const featureWalls = features.map((name) => ({
  target: `./src/features/${name}`,
  from: './src/features',
  except: [`./${name}`],
  message: 'Features never import each other. Use shared/ or the common API instead.',
}));

export default tseslint.config(
  { ignores: ['dist', 'coverage', 'node_modules', 'src/shared/api/schema.d.ts'] },
  {
    files: ['**/*.{ts,tsx}'],
    extends: [js.configs.recommended, ...tseslint.configs.strictTypeChecked],
    languageOptions: {
      ecmaVersion: 2023,
      globals: globals.browser,
      parserOptions: {
        projectService: true,
        tsconfigRootDir: import.meta.dirname,
      },
    },
    plugins: {
      'react-hooks': reactHooks,
      'react-refresh': reactRefresh,
      'import-x': importX,
    },
    rules: {
      ...reactHooks.configs.recommended.rules,
      'react-refresh/only-export-components': ['error', { allowConstantExport: true }],
      'no-console': 'error',
      'no-debugger': 'error',
      'no-restricted-syntax': [
        'error',
        {
          selector: "JSXAttribute[name.name='dangerouslySetInnerHTML']",
          message: 'Never render raw HTML (docs/ai/07, XSS).',
        },
        {
          selector: "JSXAttribute[name.name='style']",
          message: 'Use shared/ui components and design tokens, not inline styles (docs/ai/11).',
        },
      ],
      'no-restricted-globals': [
        'error',
        { name: 'localStorage', message: 'Never keep tokens or patient data in the browser.' },
        { name: 'sessionStorage', message: 'Never keep tokens or patient data in the browser.' },
      ],
      'import-x/no-restricted-paths': [
        'error',
        {
          zones: [
            ...featureWalls,
            {
              target: './src/shared',
              from: ['./src/features', './src/app'],
              message: 'shared/ must not depend on features or the app shell.',
            },
          ],
        },
      ],
      '@typescript-eslint/restrict-template-expressions': ['error', { allowNumber: true }],
    },
  },
  {
    files: ['*.config.{js,ts}'],
    extends: [tseslint.configs.disableTypeChecked],
    languageOptions: { globals: globals.node },
  },
);
