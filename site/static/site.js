// Links within the page: copy a heading's link when it is clicked, and replay
// the highlight of the target (style.css) when its fragment is clicked again.
(() => {
  const copied = document.documentElement.lang === "ja" ? "リンクをコピーしました" : "Link copied";

  // :target stays on the same element when its fragment is followed again, so
  // its animation doesn't restart by itself: drop it for one style recalculation.
  const replay = (el) => {
    el.classList.add("target-replay");
    getComputedStyle(el).animationName;
    getComputedStyle(el, "::marker").animationName;
    el.classList.remove("target-replay");
  };

  const notify = (heading) => {
    heading.querySelector(".copied")?.remove();
    const note = document.createElement("span");
    note.className = "copied";
    note.setAttribute("role", "status");
    note.textContent = copied;
    heading.append(note);
    setTimeout(() => note.remove(), 1500);
  };

  document.addEventListener("click", (e) => {
    const a = e.target.closest('a[href^="#"]');
    if (!a || e.defaultPrevented || e.button !== 0 || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey) return;
    const id = decodeURIComponent(a.hash.slice(1));
    const target = document.getElementById(id);
    if (target && decodeURIComponent(location.hash.slice(1)) === id) replay(target);
    if (a.classList.contains("heading-link") && navigator.clipboard) {
      navigator.clipboard.writeText(a.href).then(() => notify(a.parentElement), () => {});
    }
  });
})();
