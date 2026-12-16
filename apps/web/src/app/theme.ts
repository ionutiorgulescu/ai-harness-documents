import {
  Alert,
  Badge,
  Button,
  Card,
  createTheme,
  Paper,
  Title,
  type CSSVariablesResolver,
} from '@mantine/core';
import hud from './hud.module.css';

/** Status chips: green for good news, red for bad, as in the lab. */
const TONE: Record<string, string | undefined> = { green: hud.good, red: hud.bad };

/**
 * The app's look, in one place (ADR 0016): ai-harness-lab's console HUD (grid, glass panels with
 * corner brackets, monospace labels) on Mantine's components, but light: on white. Cyan is the
 * main colour, in its darker shades so text on white stays readable.
 */
export const theme = createTheme({
  primaryColor: 'cyan',
  primaryShade: 8,
  colors: {
    cyan: [
      '#e3fbff',
      '#c4f5ff',
      '#9becff',
      '#74e6ff',
      '#4de2ff',
      '#2fd8f9',
      '#17c4e6',
      '#0aa6c4',
      '#06839b',
      '#035e70',
    ],
  },
  fontFamily: "-apple-system, BlinkMacSystemFont, Inter, 'Segoe UI', sans-serif",
  fontFamilyMonospace: "ui-monospace, 'SF Mono', Menlo, Consolas, monospace",
  headings: {
    fontWeight: '500',
    sizes: { h1: { fontSize: '1.6rem' }, h3: { fontSize: '1.05rem' } },
  },
  defaultRadius: 'md',
  components: {
    Card: Card.extend({ classNames: { root: hud.panel }, defaultProps: { padding: 'lg' } }),
    Paper: Paper.extend({ classNames: { root: hud.panel } }),
    Title: Title.extend({ classNames: { root: hud.title } }),
    Button: Button.extend({ classNames: { root: hud.button } }),
    // Mantine passes `color` as inline CSS variables, so the class is picked from the prop.
    Badge: Badge.extend({
      classNames: (_theme, props) => ({ root: [hud.badge, TONE[props.color ?? '']].join(' ') }),
    }),
    Alert: Alert.extend({
      classNames: (_theme, props) => ({
        root: props.color === 'red' ? `${hud.alert} ${hud.alertBad}` : hud.alert,
      }),
    }),
  },
});

/**
 * The colours, as CSS variables for Mantine and hud.module.css. Each text colour reads at 4.5:1
 * or more on white (WCAG AA).
 */
export const cssVariables: CSSVariablesResolver = () => ({
  variables: {
    '--hud-accent': '#0aa6c4', // brackets, focus ring, button borders: not text
    '--hud-accent-rgb': '10, 166, 196',
    '--hud-line': 'rgba(30, 60, 120, 0.12)',
    '--hud-line-strong': 'rgba(30, 60, 120, 0.24)',
    '--hud-good': '#0b7f50',
    '--hud-good-rgb': '11, 127, 80',
    '--hud-bad': '#c42a47',
    '--hud-bad-rgb': '196, 42, 71',
  },
  light: {
    '--mantine-color-body': '#ffffff',
    '--mantine-color-text': '#141b2d',
    '--mantine-color-dimmed': '#5b6680',
    '--mantine-color-anchor': 'var(--mantine-color-cyan-9)',
  },
  dark: {},
});
