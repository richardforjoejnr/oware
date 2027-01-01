// Cuts painted people out of the reference pictures and gives each a pale sawn-wood edge, so they
// stand in the 3D street like painted wooden figures. Runs on the Mac, offline (Vision framework):
//   swift art/make_cutouts.swift        (from ios/apps/lelu-trotro)
import AppKit
import CoreImage
import CoreImage.CIFilterBuiltins
import Vision

struct Figure { let name, source: String; let box: CGRect; let pick: CGPoint
    var erase: [CGRect] = [] }   // pixels, top-left origin; `erase` removes strays from the figure

let figures = [
    Figure(name: "cable-seller", source: "circle", box: CGRect(x: 55, y: 330, width: 275, height: 545), pick: CGPoint(x: 145, y: 480)),
    Figure(name: "water-seller", source: "circle", box: CGRect(x: 1035, y: 385, width: 312, height: 556), pick: CGPoint(x: 1165, y: 640),
           erase: [CGRect(x: 1035, y: 385, width: 74, height: 110), CGRect(x: 1258, y: 485, width: 100, height: 75),
                   CGRect(x: 1250, y: 625, width: 100, height: 320)]),
    Figure(name: "market-shopper", source: "circle", box: CGRect(x: 0, y: 300, width: 105, height: 290), pick: CGPoint(x: 45, y: 420),
           erase: [CGRect(x: 76, y: 420, width: 40, height: 180), CGRect(x: 69, y: 508, width: 40, height: 90)]),
    Figure(name: "banana-porter", source: "makola", box: CGRect(x: 0, y: 290, width: 130, height: 280), pick: CGPoint(x: 60, y: 430)),
    Figure(name: "fabric-buyer", source: "makola", box: CGRect(x: 1570, y: 290, width: 102, height: 325), pick: CGPoint(x: 1625, y: 420)),
]
let context = CIContext()
let scale: CGFloat = 2, margin: CGFloat = 24

for f in figures {
    let image = CIImage(contentsOf: URL(fileURLWithPath: "art/reference/\(f.source).png"))!
    let h = image.extent.height
    let rect = CGRect(x: f.box.minX, y: h - f.box.maxY, width: f.box.width, height: f.box.height)
    let crop = image.cropped(to: rect)
        .transformed(by: .init(translationX: -rect.minX, y: -rect.minY))
        .applyingFilter("CILanczosScaleTransform", parameters: ["inputScale": scale])
    let cg = context.createCGImage(crop, from: crop.extent)!
    let handler = VNImageRequestHandler(cgImage: cg)
    let request = VNGenerateForegroundInstanceMaskRequest()
    try handler.perform([request])
    guard let found = request.results?.first else { print("\(f.name): nobody found"); continue }
    // The instance under the picked point, or everything found if the point misses.
    let map = found.instanceMask
    CVPixelBufferLockBaseAddress(map, .readOnly)
    let mw = CVPixelBufferGetWidth(map), mh = CVPixelBufferGetHeight(map), row = CVPixelBufferGetBytesPerRow(map)
    let px = min(mw - 1, Int((f.pick.x - f.box.minX) / f.box.width * CGFloat(mw)))
    let py = min(mh - 1, Int((f.pick.y - f.box.minY) / f.box.height * CGFloat(mh)))
    let id = Int(CVPixelBufferGetBaseAddress(map)!.assumingMemoryBound(to: UInt8.self)[py * row + px])
    CVPixelBufferUnlockBaseAddress(map, .readOnly)
    var mask = CIImage(cvPixelBuffer: try found.generateScaledMaskForImage(
        forInstances: id > 0 ? IndexSet(integer: id) : found.allInstances, from: handler))
    for r in f.erase {
        let hole = CGRect(x: (r.minX - f.box.minX) * scale, y: (f.box.maxY - r.maxY) * scale,
                          width: r.width * scale, height: r.height * scale)
        mask = CIImage(color: .black).cropped(to: hole.intersection(crop.extent)).composited(over: mask)
    }
    // Wood edge: the mask grown by a few pixels, filled with pale wood, behind the figure.
    let canvas = crop.extent.insetBy(dx: -margin, dy: -margin)
    let clearMask = mask.composited(over: CIImage(color: .black).cropped(to: canvas))
    let grown = clearMask.applyingFilter("CIMorphologyMaximum", parameters: ["inputRadius": 9])
        .applyingFilter("CIGaussianBlur", parameters: ["inputRadius": 1.2]).cropped(to: canvas)
    let wood = CIImage(color: CIColor(red: 0.87, green: 0.70, blue: 0.46)).cropped(to: canvas)
    let empty = CIImage(color: .clear).cropped(to: canvas)
    let edge = wood.applyingFilter("CIBlendWithMask", parameters: ["inputBackgroundImage": empty, "inputMaskImage": grown])
    let out = crop.applyingFilter("CIBlendWithMask", parameters: ["inputBackgroundImage": edge, "inputMaskImage": clearMask])
    try context.writePNGRepresentation(of: out, to: URL(fileURLWithPath: "LeluTrotro/Resources/Cutouts/\(f.name).png"),
                                       format: .RGBA8, colorSpace: CGColorSpace(name: CGColorSpace.sRGB)!)
    print(f.name, "instances", found.allInstances.count, "picked", id, Int(canvas.width), "x", Int(canvas.height))
}
