import UIKit

/// Dibuja códigos QR sin CoreImage. En un iPhone con jailbreak la app corre fuera del sandbox y ahí
/// CoreImage/Metal pueden cerrarla de golpe o faltar memoria con el servidor encendido; esto son puros números.
/// Modo de bytes, corrección M, versiones 1 a 20 (hasta unas 660 letras).
enum QR {
    private static let ecc = [0, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26]
    private static let blk = [0, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16]
    private static func raw(_ v: Int) -> Int {
        var r = (16 * v + 128) * v + 64
        if v >= 2 { let n = v / 7 + 2; r -= (25 * n - 10) * n - 55; if v >= 7 { r -= 36 } }
        return r
    }
    private static func mul(_ x: Int, _ y: Int) -> Int {
        var z = 0
        for i in stride(from: 7, through: 0, by: -1) { z = (z << 1) ^ ((z >> 7) * 0x11D); z ^= ((y >> i) & 1) * x }
        return z
    }
    private static func divisor(_ d: Int) -> [Int] {
        var r = [Int](repeating: 0, count: d - 1) + [1], root = 1
        for _ in 0..<d {
            for j in 0..<d { r[j] = mul(r[j], root); if j + 1 < d { r[j] ^= r[j + 1] } }
            root = mul(root, 2)
        }
        return r
    }
    private static func rest(_ data: [Int], _ dv: [Int]) -> [Int] {
        var r = [Int](repeating: 0, count: dv.count)
        for b in data { let f = b ^ r.removeFirst(); r.append(0); for i in dv.indices { r[i] ^= mul(dv[i], f) } }
        return r
    }
    private static func dark(_ k: Int, _ x: Int, _ y: Int) -> Bool {
        switch k {
        case 0: return (x + y) % 2 == 0
        case 1: return y % 2 == 0
        case 2: return x % 3 == 0
        case 3: return (x + y) % 3 == 0
        case 4: return (x / 3 + y / 2) % 2 == 0
        case 5: return x * y % 2 + x * y % 3 == 0
        case 6: return (x * y % 2 + x * y % 3) % 2 == 0
        default: return ((x + y) % 2 + x * y % 3) % 2 == 0
        }
    }

    private struct Grid {
        let s: Int; var m: [Bool]; var fn: [Bool]
        init(_ s: Int) { self.s = s; m = .init(repeating: false, count: s * s); fn = m }
        mutating func fix(_ x: Int, _ y: Int, _ b: Bool) { m[y * s + x] = b; fn[y * s + x] = true }
        mutating func format(_ mask: Int) {
            var r = mask
            for _ in 0..<10 { r = (r << 1) ^ ((r >> 9) * 0x537) }
            let b = ((mask << 10) | r) ^ 0x5412
            func g(_ i: Int) -> Bool { (b >> i) & 1 == 1 }
            for i in 0..<6 { fix(8, i, g(i)) }
            fix(8, 7, g(6)); fix(8, 8, g(7)); fix(7, 8, g(8))
            for i in 9..<15 { fix(14 - i, 8, g(i)) }
            for i in 0..<8 { fix(s - 1 - i, 8, g(i)) }
            for i in 8..<15 { fix(8, s - 15 + i, g(i)) }
            fix(8, s - 8, true)
        }
        /// Mientras menos manchas y rayas largas, más fácil de leer.
        var penalty: Int {
            var p = 0
            for y in 0..<s { for x in 0..<s {
                let c = m[y * s + x]
                if x > 3, (1...4).allSatisfy({ m[y * s + x - $0] == c }) { p += 1 }
                if y > 3, (1...4).allSatisfy({ m[(y - $0) * s + x] == c }) { p += 1 }
                if x > 0, y > 0, m[(y - 1) * s + x] == c, m[y * s + x - 1] == c, m[(y - 1) * s + x - 1] == c { p += 3 }
            } }
            return p
        }
    }

    /// Cuadritos negros por filas y cuántos hay por lado.
    static func make(_ text: String) -> (side: Int, dark: [Bool])? {
        let data = [UInt8](text.utf8).map(Int.init)
        func cap(_ v: Int) -> Int { (raw(v) / 8 - ecc[v] * blk[v]) * 8 }
        guard let v = (1...20).first(where: { 4 + ($0 < 10 ? 8 : 16) + 8 * data.count <= cap($0) }) else { return nil }
        var bits: [Int] = []
        func put(_ x: Int, _ n: Int) { for i in stride(from: n - 1, through: 0, by: -1) { bits.append((x >> i) & 1) } }
        put(4, 4); put(data.count, v < 10 ? 8 : 16); data.forEach { put($0, 8) }
        put(0, min(4, cap(v) - bits.count)); put(0, (8 - bits.count % 8) % 8)
        var pad = 0xEC
        while bits.count < cap(v) { put(pad, 8); pad ^= 0xEC ^ 0x11 }
        let words = stride(from: 0, to: bits.count, by: 8).map { i in bits[i..<i + 8].reduce(0) { $0 << 1 | $1 } }

        let nb = blk[v], e = ecc[v], total = raw(v) / 8, short = nb - total % nb, len = total / nb, dv = divisor(e)
        var blocks: [[Int]] = [], k = 0
        for i in 0..<nb { let n = len - e + (i < short ? 0 : 1), d = Array(words[k..<k + n]); k += n; blocks.append(d + (i < short ? [-1] : []) + rest(d, dv)) }
        var out: [Int] = []
        for i in blocks[0].indices { for b in blocks where b[i] >= 0 { out.append(b[i]) } }

        let s = v * 4 + 17
        var g = Grid(s)
        for i in 0..<s { g.fix(6, i, i % 2 == 0); g.fix(i, 6, i % 2 == 0) }
        for (cx, cy) in [(3, 3), (s - 4, 3), (3, s - 4)] {
            for dy in -4...4 { for dx in -4...4 {
                let x = cx + dx, y = cy + dy, d = max(abs(dx), abs(dy))
                if x >= 0, x < s, y >= 0, y < s { g.fix(x, y, d != 2 && d != 4) }
            } }
        }
        if v > 1 {
            let n = v / 7 + 2, st = (v * 8 + n * 3 + 5) / (n * 4 - 4) * 2
            let al: [Int] = [6] + (0..<n - 1).map { s - 7 - $0 * st }.reversed()
            for i in 0..<n { for j in 0..<n where !((i == 0 && j == 0) || (i == 0 && j == n - 1) || (i == n - 1 && j == 0)) {
                for dy in -2...2 { for dx in -2...2 { g.fix(al[i] + dx, al[j] + dy, max(abs(dx), abs(dy)) != 1) } }
            } }
        }
        g.format(0)
        if v >= 7 {
            var r = v
            for _ in 0..<12 { r = (r << 1) ^ ((r >> 11) * 0x1F25) }
            let b = (v << 12) | r
            for i in 0..<18 { let a = s - 11 + i % 3, c = i / 3, on = (b >> i) & 1 == 1; g.fix(a, c, on); g.fix(c, a, on) }
        }
        var i = 0, right = s - 1
        while right >= 1 {
            if right == 6 { right = 5 }
            for vert in 0..<s { for j in 0..<2 {
                let x = right - j, y = (right + 1) & 2 == 0 ? s - 1 - vert : vert
                if !g.fn[y * s + x], i < out.count * 8 { g.m[y * s + x] = (out[i >> 3] >> (7 - (i & 7))) & 1 == 1; i += 1 }
            } }
            right -= 2
        }
        var best: Grid?, low = Int.max
        for mask in 0..<8 {
            var t = g
            for y in 0..<s { for x in 0..<s where !t.fn[y * s + x] && dark(mask, x, y) { t.m[y * s + x].toggle() } }
            t.format(mask)
            let p = t.penalty
            if p < low { low = p; best = t }
        }
        return best.map { (s, $0.m) }
    }

    private static var last: (String, UIImage)?
    /// Imagen lista para pantalla, con el margen blanco que pide la norma.
    @MainActor static func image(_ text: String) -> UIImage? {
        if let l = last, l.0 == text { return l.1 }
        guard let q = make(text) else { return nil }
        let w = q.side + 8
        var px = [UInt8](repeating: 255, count: w * w)
        for y in 0..<q.side { for x in 0..<q.side where q.dark[y * q.side + x] { px[(y + 4) * w + x + 4] = 0 } }
        guard let p = CGDataProvider(data: Data(px) as CFData),
              let c = CGImage(width: w, height: w, bitsPerComponent: 8, bitsPerPixel: 8, bytesPerRow: w, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGBitmapInfo(rawValue: 0), provider: p, decode: nil, shouldInterpolate: false, intent: .defaultIntent) else { return nil }
        let i = UIImage(cgImage: c); last = (text, i); return i
    }
}
