import js from '@eslint/js'
import { defineConfig } from 'eslint/config'
import reactHooks from 'eslint-plugin-react-hooks'
import globals from 'globals'
import tseslint from 'typescript-eslint'

export default defineConfig(
  { ignores: ['dist', 'coverage'] },
  js.configs.recommended,
  tseslint.configs.recommended,
  reactHooks.configs.flat.recommended,
  {
    languageOptions: { globals: globals.browser },
  },
  {
    // RN15: cor e estilo só vêm dos tokens e dos CSS Modules, nunca do TS/TSX.
    files: ['src/**/*.{ts,tsx}'],
    ignores: ['src/**/*.test.{ts,tsx}'],
    rules: {
      'no-restricted-syntax': [
        'error',
        {
          selector: 'Literal[value=/^#[0-9a-fA-F]{3,8}$/]',
          message: 'Cor hexadecimal literal: use os tokens do tokens.css.',
        },
        {
          selector: 'Literal[value=/^(rgba?|hsla?)\\(/i]',
          message: 'Cor funcional literal: use os tokens do tokens.css.',
        },
        {
          selector: 'TemplateElement[value.raw=/^(#[0-9a-fA-F]{3,8}$|(rgba?|hsla?)\\()/i]',
          message: 'Cor literal em template: use os tokens do tokens.css.',
        },
        {
          selector: 'JSXAttribute[name.name="style"]',
          message: 'Estilo inline proibido: use CSS Modules com os tokens.',
        },
      ],
    },
  },
)
