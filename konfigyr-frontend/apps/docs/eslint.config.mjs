import baseConfig from '@konfigyr/config/eslint';

const eslintConfig = [
  ...baseConfig,
  {
    ignores: [
      '.nitro/',
      '.output/',
      '.tanstack/',
    ],
  },
];

export default eslintConfig;
