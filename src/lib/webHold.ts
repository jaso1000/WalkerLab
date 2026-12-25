// Web: lets a press-and-hold on a card open its menu. Left alone, the browser takes the press over
// first - a mouse that moves a hair starts dragging the poster, and phones offer to save the
// picture or select the title - and the card never hears that it was held. Call once at startup.
export function installWebHold() {
  if (typeof document === 'undefined' || document.getElementById('wl-hold')) return;
  const st = document.createElement('style');
  st.id = 'wl-hold';
  st.textContent =
    'img{-webkit-user-drag:none;-webkit-touch-callout:none;-webkit-user-select:none;user-select:none}' +
    '[tabindex="0"]:not(input):not(textarea),[tabindex="0"] *:not(input):not(textarea){-webkit-touch-callout:none;-webkit-user-select:none;user-select:none}';
  document.head.appendChild(st);
  // Firefox has no user-drag; stopped here, before react-native-web takes it as the press being cancelled.
  window.addEventListener(
    'dragstart',
    (e) => {
      if (!(e.target instanceof HTMLImageElement)) return;
      e.preventDefault();
      e.stopImmediatePropagation();
    },
    true
  );
}

// Web: while a pop-up is open, drops a click that began before it did. Letting go of a held card
// clicks whatever is now under the finger - the backdrop, closing the menu, or worse, a row in it.
export function ignoreLeftoverClick() {
  if (typeof window === 'undefined' || !window.addEventListener) return undefined;
  let pressed = false;
  const down = () => {
    pressed = true;
  };
  const click = (e: MouseEvent) => {
    if (pressed || e.detail === 0) return; // detail 0: Enter or Space on a row
    e.preventDefault();
    e.stopImmediatePropagation();
  };
  window.addEventListener('pointerdown', down, true);
  window.addEventListener('click', click, true);
  return () => {
    window.removeEventListener('pointerdown', down, true);
    window.removeEventListener('click', click, true);
  };
}
