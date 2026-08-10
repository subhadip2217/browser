# Equation Grapher

An interactive web platform that lets you **draw beautiful mathematical graphs from equations** — with smooth animated drawing.

Perfect for learning, exploring curves, or just watching math come to life.

![License](https://img.shields.io/badge/license-MIT-blue)
![Pure HTML/CSS/JS](https://img.shields.io/badge/stack-HTML%20%2B%20CSS%20%2B%20JS-orange)

## Features

- **Three equation modes**
  - Explicit: `y = f(x)`
  - Parametric: `x(t)`, `y(t)`
  - Polar: `r(θ)`
- **Animated drawing** — curves are drawn progressively so you can watch them form
- **Gallery of classic & beautiful curves**
  - Heart of Love
  - Rose curves
  - Cardioid
  - Butterfly curve
  - Archimedean Spiral
  - Lemniscate (∞)
  - Lissajous figures
  - and more…
- Real-time color, thickness and animation speed controls
- Dark / Light theme
- Export graph as PNG
- Fully responsive
- Zero backend — works offline after first load
- Powered by [math.js](https://mathjs.org/) for safe expression evaluation

## Live Demo

After you push this repo to GitHub:

1. Go to **Settings → Pages**
2. Source: Deploy from branch `main` / root
3. Your site will be available at `https://yourusername.github.io/equation-grapher`

## How to Use

1. **Pick from Gallery**  
   Click any curve on the left. It will slowly draw itself while showing the equation and a short description.

2. **Write your own equation**
   - Choose mode (y=, Parametric, or Polar)
   - Type the expression(s)
   - Click **Plot** or **Animate**

3. **Tips**
   - Use `t` or `theta` as the parameter
   - Examples:
     - `sin(x) * x`
     - `16*sin(t)^3` and `13*cos(t)-5*cos(2*t)-2*cos(3*t)-cos(4*t)` (heart)
     - `1 + cos(theta)` (cardioid)

## Project Structure

```
equation-grapher/
├── index.html      # Main page
├── style.css       # Styling + themes
├── script.js       # All logic (canvas, animation, gallery)
└── README.md
```

## Local Development

Just open `index.html` in a modern browser, or use a simple local server:

```bash
# Python
python -m http.server 8000

# or Node
npx serve .
```

Then visit `http://localhost:8000`.

## Customization Ideas

- Add more curves to the `gallery` array in `script.js`
- Change default colors / scales
- Add sound effects while drawing
- Support implicit equations
- Add zoom & pan with mouse
- Save favorite equations to localStorage
- Generate shareable links with URL parameters

## Tech Stack

- Vanilla HTML, CSS & JavaScript
- Canvas API for rendering
- [math.js](https://cdnjs.cloudflare.com/ajax/libs/mathjs/) (CDN)

No frameworks, no build step.

## License

MIT — feel free to use, modify and share.

---

Made with ❤️ and mathematics.
