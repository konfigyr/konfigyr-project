import babel from '@rolldown/plugin-babel';

/**
 * Vite plugin that runs the React Compiler over application sources.
 */
export function reactCompiler() {
  return babel({
    include: /\.[jt]sx?$/,
    plugins: ['babel-plugin-react-compiler'],
  });
}
