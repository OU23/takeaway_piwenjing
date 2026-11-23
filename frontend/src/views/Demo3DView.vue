<template>
  <div class="demo3d">
    <header class="demo3d__head">
      <button class="icon-btn" @click="$router.back()" aria-label="返回">
        <span class="back-arrow">‹</span>
      </button>
      <div>
        <h1>3D 参数配置器</h1>
        <p>原生 WebGL · 零依赖 · 拖拽旋转 / 滚轮缩放</p>
      </div>
    </header>

    <div class="demo3d__body">
      <!-- 画布区 -->
      <div class="stage-wrap">
        <canvas ref="canvasEl" class="stage" @pointerdown="onDown" @pointermove="onMove"
                @pointerup="onUp" @pointercancel="onUp" @wheel.prevent="onWheel" />
        <div class="stage__hint">拖拽旋转 · 滚轮缩放</div>
        <div v-if="glError" class="stage__error">{{ glError }}</div>
      </div>

      <!-- 参数面板 -->
      <aside class="panel">
        <div class="panel__title">参数调节</div>

        <div class="field">
          <div class="field__label"><span>缩放</span><b>{{ state.size.toFixed(1) }}</b></div>
          <input v-model.number="state.size" type="range" min="0.5" max="2" step="0.1" class="slider" />
        </div>

        <div class="field">
          <div class="field__label"><span>自转速度</span><b>{{ state.speed.toFixed(1) }}x</b></div>
          <input v-model.number="state.speed" type="range" min="0" max="3" step="0.1" class="slider" />
        </div>

        <div class="field">
          <div class="field__label"><span>色相 (H)</span><b>{{ state.hue }}°</b></div>
          <input v-model.number="state.hue" type="range" min="0" max="360" step="1" class="slider slider--hue" />
        </div>

        <div class="field">
          <div class="field__label"><span>饱和度</span><b>{{ state.sat }}%</b></div>
          <input v-model.number="state.sat" type="range" min="20" max="100" step="1" class="slider" />
        </div>

        <div class="preview-row">
          <div class="swatch" :style="{ background: swatchColor }"></div>
          <code>{{ swatchColor }}</code>
        </div>

        <div class="panel__actions">
          <button class="btn ghost" @click="reset">重置参数</button>
          <button class="btn primary" @click="state.speed = state.speed > 0 ? 0 : 1">
            {{ state.speed > 0 ? '暂停自转' : '开始自转' }}
          </button>
        </div>

        <div class="panel__note">
          提示：本页为技术演示，展示「原生 WebGL 占位模型 + 参数面板 + 响应式布局」的实现方式。
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'

const canvasEl = ref(null)
const glError = ref('')
const state = reactive({ size: 1, speed: 1, hue: 22, sat: 80 })

const swatchColor = computed(() => hslToHex(state.hue, state.sat, 55))

let gl, program, mesh, raf
let rotX = -0.4, rotY = 0.6, drag = false, lastX = 0, lastY = 0
let disposed = false

/* ---------- WebGL 着色器 ---------- */
const VS = `
attribute vec3 aPos;
attribute vec3 aNormal;
uniform mat4 uMVP;
uniform mat4 uModel;
varying vec3 vNormal;
void main() {
  vNormal = mat3(uModel) * aNormal;
  gl_Position = uMVP * vec4(aPos, 1.0);
}`
const FS = `
precision mediump float;
varying vec3 vNormal;
uniform vec3 uColor;
void main() {
  vec3 n = normalize(vNormal);
  float light = 0.35 + 0.65 * max(dot(n, normalize(vec3(0.4, 0.8, 0.6))), 0.0);
  gl_FragColor = vec4(uColor * light, 1.0);
}`

function compile(type, src) {
  const s = gl.createShader(type)
  gl.shaderSource(s, src)
  gl.compileShader(s)
  if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) {
    throw new Error(gl.getShaderInfoLog(s) || '着色器编译失败')
  }
  return s
}

function createProgram() {
  const p = gl.createProgram()
  gl.attachShader(p, compile(gl.VERTEX_SHADER, VS))
  gl.attachShader(p, compile(gl.FRAGMENT_SHADER, FS))
  gl.linkProgram(p)
  if (!gl.getProgramParameter(p, gl.LINK_STATUS)) {
    throw new Error(gl.getProgramInfoLog(p) || '着色器链接失败')
  }
  return p
}

/* ---------- 立方体顶点（位置 + 法线） ---------- */
function buildCube() {
  const faces = [
    { n: [0, 0, 1], v: [[-1,-1,1],[1,-1,1],[1,1,1],[-1,-1,1],[1,1,1],[-1,1,1]] },
    { n: [0, 0,-1], v: [[1,-1,-1],[-1,-1,-1],[-1,1,-1],[1,-1,-1],[-1,1,-1],[1,1,-1]] },
    { n: [0, 1, 0], v: [[-1,1,1],[1,1,1],[1,1,-1],[-1,1,1],[1,1,-1],[-1,1,-1]] },
    { n: [0,-1, 0], v: [[-1,-1,-1],[1,-1,-1],[1,-1,1],[-1,-1,-1],[1,-1,1],[-1,-1,1]] },
    { n: [1, 0, 0], v: [[1,-1,1],[1,-1,-1],[1,1,-1],[1,-1,1],[1,1,-1],[1,1,1]] },
    { n: [-1,0, 0], v: [[-1,-1,-1],[-1,-1,1],[-1,1,1],[-1,-1,-1],[-1,1,1],[-1,1,-1]] }
  ]
  const data = []
  for (const f of faces) for (const v of f.v) data.push(...v, ...f.n)
  return new Float32Array(data)
}

/* ---------- 矩阵工具 ---------- */
function perspective(fovy, aspect, near, far) {
  const f = 1 / Math.tan(fovy / 2), nf = 1 / (near - far)
  return new Float32Array([
    f/aspect,0,0,0, 0,f,0,0, 0,0,(far+near)*nf,-1, 0,0,2*far*near*nf,0
  ])
}
function multiply(a, b) {
  const o = new Float32Array(16)
  for (let i=0;i<4;i++) for (let j=0;j<4;j++) {
    let s=0; for (let k=0;k<4;k++) s += a[k*4+j]*b[i*4+k]
    o[i*4+j]=s
  }
  return o
}
function modelMatrix(rx, ry, scale) {
  const cx=Math.cos(rx),sx=Math.sin(rx),cy=Math.cos(ry),sy=Math.sin(ry)
  // Ry * Rx * S
  return new Float32Array([
    cy*scale, 0, -sy*scale, 0,
    sx*sy*scale, cx*scale, sx*cy*scale, 0,
    cx*sy*scale, -sx*scale, cx*cy*scale, 0,
    0,0,0,1
  ])
}

function hslToHex(h, s, l) {
  s/=100; l/=100
  const k=n=>(n+h/30)%12
  const a=s*Math.min(l,1-l)
  const f=n=>l-a*Math.max(-1,Math.min(k(n)-3,Math.min(9-k(n),1)))
  const to=v=>Math.round(255*v).toString(16).padStart(2,'0')
  return '#'+to(f(0))+to(f(8))+to(f(4))
}

function hexToRgb(hex) {
  const n = parseInt(hex.slice(1), 16)
  return [(n>>16&255)/255, (n>>8&255)/255, (n&255)/255]
}

/* ---------- 渲染 ---------- */
function resize() {
  if (!canvasEl.value || !gl) return
  const dpr = Math.min(window.devicePixelRatio || 1, 2)
  const w = canvasEl.value.clientWidth, h = canvasEl.value.clientHeight
  canvasEl.value.width = Math.max(1, w * dpr)
  canvasEl.value.height = Math.max(1, h * dpr)
  gl.viewport(0, 0, canvasEl.value.width, canvasEl.value.height)
}

function frame() {
  if (disposed || !gl) return
  resize()
  if (state.speed > 0) rotY += 0.006 * state.speed

  const model = modelMatrix(rotX, rotY, state.size)
  const proj = perspective(Math.PI/4, canvasEl.value.width/canvasEl.value.height, 0.1, 100)
  const view = new Float32Array([1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,-5,1])
  const mvp = multiply(proj, multiply(view, model))

  gl.clearColor(0.07, 0.08, 0.10, 1)
  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT)
  gl.enable(gl.DEPTH_TEST)
  gl.useProgram(program)
  gl.uniformMatrix4fv(gl.getUniformLocation(program,'uMVP'), false, mvp)
  gl.uniformMatrix4fv(gl.getUniformLocation(program,'uModel'), false, model)
  const rgb = hexToRgb(swatchColor.value)
  gl.uniform3f(gl.getUniformLocation(program,'uColor'), rgb[0], rgb[1], rgb[2])
  gl.drawArrays(gl.TRIANGLES, 0, 36)
  raf = requestAnimationFrame(frame)
}

function onDown(e) { drag=true; lastX=e.clientX; lastY=e.clientY; canvasEl.value.setPointerCapture(e.pointerId) }
function onMove(e) {
  if (!drag) return
  rotY += (e.clientX-lastX)*0.01
  rotX += (e.clientY-lastY)*0.01
  lastX=e.clientX; lastY=e.clientY
}
function onUp() { drag=false }
function onWheel(e) {
  state.size = Math.min(2, Math.max(0.5, state.size - Math.sign(e.deltaY)*0.1))
}
function reset() { Object.assign(state, { size:1, speed:1, hue:22, sat:80 }); rotX=-0.4; rotY=0.6 }

watch(() => [state.hue, state.sat], () => { /* 颜色在 frame 中实时读取 */ })

onMounted(() => {
  try {
    gl = canvasEl.value.getContext('webgl') || canvasEl.value.getContext('experimental-webgl')
    if (!gl) throw new Error('当前浏览器不支持 WebGL')
    program = createProgram()
    const buf = gl.createBuffer()
    gl.bindBuffer(gl.ARRAY_BUFFER, buf)
    gl.bufferData(gl.ARRAY_BUFFER, buildCube(), gl.STATIC_DRAW)
    const stride = 6*4
    const aPos = gl.getAttribLocation(program,'aPos')
    const aNormal = gl.getAttribLocation(program,'aNormal')
    gl.enableVertexAttribArray(aPos)
    gl.vertexAttribPointer(aPos, 3, gl.FLOAT, false, stride, 0)
    gl.enableVertexAttribArray(aNormal)
    gl.vertexAttribPointer(aNormal, 3, gl.FLOAT, false, stride, 12)
    frame()
  } catch (e) {
    glError.value = 'WebGL 初始化失败：' + e.message
  }
})
onBeforeUnmount(() => { disposed=true; cancelAnimationFrame(raf) })
</script>

<style scoped>
.demo3d { min-height: 100vh; background: #0e1014; color: #e8eaed; }
.demo3d__head { display:flex; align-items:center; gap:14px; padding:18px 22px; border-bottom:1px solid #262a31; }
.demo3d__head h1 { margin:0; font-size:19px; font-weight:700; }
.demo3d__head p { margin:4px 0 0; font-size:12px; color:#8b929c; }
.icon-btn { width:34px; height:34px; border:1px solid #333842; background:#191d24; color:#e8eaed; border-radius:9px; cursor:pointer; font-size:22px; line-height:1; }
.back-arrow { position:relative; top:-2px; }

.demo3d__body { display:flex; gap:20px; padding:20px; min-height: calc(100vh - 84px); }
.stage-wrap { flex:1; position:relative; min-height:420px; border:1px solid #262a31; border-radius:14px; overflow:hidden; background:#12151a; }
.stage { width:100%; height:100%; display:block; touch-action:none; cursor:grab; }
.stage:active { cursor:grabbing; }
.stage__hint { position:absolute; left:14px; bottom:12px; font-size:12px; color:#6f7681; background:rgba(20,23,28,.75); padding:5px 10px; border-radius:6px; pointer-events:none; }
.stage__error { position:absolute; inset:0; display:flex; align-items:center; justify-content:center; color:#f7768e; font-size:14px; }

.panel { width:320px; flex:none; background:#171b22; border:1px solid #262a31; border-radius:14px; padding:20px; align-self:flex-start; }
.panel__title { font-size:15px; font-weight:700; margin-bottom:20px; }
.field { margin-bottom:20px; }
.field__label { display:flex; justify-content:space-between; font-size:13px; color:#a8afb9; margin-bottom:9px; }
.field__label b { color:#fff; font-variant-numeric:tabular-nums; }
.slider { width:100%; height:4px; -webkit-appearance:none; appearance:none; background:#333842; border-radius:4px; outline:none; }
.slider::-webkit-slider-thumb { -webkit-appearance:none; width:16px; height:16px; border-radius:50%; background:#7aa2f7; cursor:pointer; border:2px solid #171b22; }
.slider::-moz-range-thumb { width:16px; height:16px; border-radius:50%; background:#7aa2f7; cursor:pointer; border:2px solid #171b22; }
.slider--hue { background:linear-gradient(90deg,#f00,#ff0,#0f0,#0ff,#00f,#f0f,#f00); }

.preview-row { display:flex; align-items:center; gap:12px; padding:12px 0; border-top:1px solid #262a31; }
.swatch { width:40px; height:40px; border-radius:9px; border:1px solid #3a404a; }
.preview-row code { font-size:13px; color:#9aa1ab; }
.panel__actions { display:flex; gap:10px; margin-top:8px; }
.btn { flex:1; padding:9px 0; border-radius:8px; font-size:13px; cursor:pointer; border:1px solid #3a404a; }
.btn.ghost { background:#1d2229; color:#c8cdd5; }
.btn.primary { background:#7aa2f7; color:#12151a; border-color:#7aa2f7; font-weight:600; }
.panel__note { margin-top:18px; font-size:11px; line-height:1.6; color:#6f7681; }

/* 移动端：底部面板改为垂直堆叠 */
@media (max-width: 760px) {
  .demo3d__body { flex-direction:column; padding:12px; gap:12px; }
  .stage-wrap { min-height:340px; height:46vh; flex:none; }
  .panel { width:100%; padding:16px; }
  .field { margin-bottom:16px; }
}
</style>
