// The heart used everywhere likes appear. Drawn, not the ♡/♥ characters: a font's heart is tall
// and thin, differs per device, and some devices paint ♥ as a red emoji. It takes the colour of
// the text around it, so it follows the theme.
//   <HeartIcon />                 outline, for a like button
//   <HeartIcon filled inline />   filled, sitting in a line of text
export default function HeartIcon({ filled = false, inline = false }) {
  const className = `like-heart${filled ? ' like-heart--filled' : ''}${inline ? ' like-heart--inline' : ''}`;
  return (
    <svg className={className} viewBox="1 2.4 22 19.4" width="17" height="15" aria-hidden="true"
      fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinecap="round" strokeLinejoin="round">
      <path d="M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z" />
    </svg>
  );
}
