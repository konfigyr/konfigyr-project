import babel from '@rolldown/plugin-babel';

/**
 * Vite plugin that runs the React Compiler over application sources.
 */
export function reactCompiler() {
  return babel({
    plugins: ['babel-plugin-react-compiler'],
  });
}
