const c = (v) => `rgb(var(--${v}) / <alpha-value>)`
/** @type {import('tailwindcss').Config} */
export default {
  content: ['./src/interfaces/**/*.html', './src/**/*.{ts,tsx}'],
  theme: {
    extend: {
      colors: {
        canvas: c('canvas'), panel: c('panel'), sunken: c('sunken'), line: c('line'),
        ink: c('ink'), muted: c('muted'), accent: c('accent'), onaccent: c('on-accent'), danger: c('danger'),
      },
      fontFamily: {
        sans: ['ui-rounded', '"SF Pro Rounded"', '"Segoe UI Variable"', '"Segoe UI"', 'Roboto', 'system-ui', '-apple-system', 'sans-serif'],
      },
      boxShadow: { sheet: '0 -10px 40px rgb(0 0 0 / .20)', pop: '0 12px 32px rgb(0 0 0 / .20)' },
      keyframes: {
        fade: { from: { opacity: '0' }, to: { opacity: '1' } },
        rise: { from: { opacity: '0', transform: 'translateY(14px)' }, to: { opacity: '1', transform: 'none' } },
      },
      animation: { fade: 'fade .16s ease-out', rise: 'rise .2s ease-out' },
    },
  },
  plugins: [],
}
