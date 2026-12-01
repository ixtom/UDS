function formatAll(selector, options) {
    document.querySelectorAll(selector).forEach(function (element) {
        element.textContent = new Intl.DateTimeFormat(undefined, options)
            .format(new Date(element.dateTime));
    });
}

formatAll(".convert-to-local-date", {
    month: "short",
    day: "numeric",
    year: "numeric",
});

formatAll(".convert-to-local-date-and-time", {
    month: "short",
    day: "numeric",
    year: "numeric",
    hour: "numeric",
    minute: "2-digit",
});

const countdowns = document.getElementsByClassName("countdown");
if (countdowns) {
  for (const countdown of countdowns) {
    const end = new Date(countdown.dataset.end).getTime();

    function tick() {
      const ms = end - Date.now();
      if (ms <= 0) {
          countdown.textContent = "0s (refresh the page)";
          return;
      }
      const s = Math.floor(ms / 1000);
      const d = Math.floor(s / 86400);
      const h = Math.floor((s % 86400) / 3600);
      const m = Math.floor((s % 3600) / 60);
      countdown.textContent = d + "d " + h + "h " + m + "m " + (s % 60) + "s";
    }

    tick();
    setInterval(tick, 1000);
  }
}
