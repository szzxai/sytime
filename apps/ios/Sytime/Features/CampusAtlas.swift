import SceneKit
import SwiftUI
import UIKit
import UIKit.UIGestureRecognizerSubclass

// Each mode uses the same survey and local coordinates as the website.
enum CampusMapMode: String, CaseIterable, Identifiable {
  case overview = "2.5D"
  case flat = "2D"
  case experimental = "实验性"
  var id: String { rawValue }
  var initialPitch: Double { self == .flat ? 0 : self == .experimental ? 42 : 32 }
  var maximumPitch: Double { self == .flat ? 0 : self == .experimental ? 60 : 55 }
  var initialBearing: Double { self == .experimental ? -18 : -22 }
}

struct CampusSceneData: Decodable {
  struct Shape: Decodable {
    let rings: [[[Double]]]
    let line: Bool
    let width: Double
    let color: String
    let place: String?
    let building: Bool
    let height: Double
    let base: Double
  }
  struct Mesh: Decodable {
    let place: String?
    let color: String
    let vertices: [Float]
  }
  struct Detail: Decodable {
    let text: String
    let height: Double
  }
  struct IndoorPlan: Decodable, Hashable {
    struct Corridor: Decodable, Hashable, Identifiable {
      let id: String
      let name: String
      let anchor: [Double]
      let ring: [[Double]]
    }
    struct Space: Decodable, Hashable, Identifiable {
      let id: String
      let name: String
      let shortName: String?
      let category: String
      let categoryName: String
      let anchor: [Double]
      let ring: [[Double]]
      var displayName: String { shortName ?? name }
    }
    struct Floor: Decodable, Hashable, Identifiable {
      let level: Int
      let code: String
      let name: String
      let outline: [[Double]]
      let corridors: [Corridor]
      let spaces: [Space]
      var id: Int { level }
    }
    let placeId: String
    let floorHeight: Double
    let wallHeight: Double
    let shellHeight: Double
    let shellCutHeight: Double
    let center: [Double]
    let span: [Double]
    let floors: [Floor]
    var lowestFloor: Floor? { floors.min(by: { $0.level < $1.level }) }
  }
  let overview: [Shape]
  let experimental: [Shape]
  let meshes: [Mesh]
  let details: [String: Detail]
  let indoors: [String: IndoorPlan]?
  static let bundled: CampusSceneData? = {
    guard let url = Bundle.main.url(forResource: "CampusScene", withExtension: "json"),
      let data = try? Data(contentsOf: url)
    else { return nil }
    return try? JSONDecoder().decode(Self.self, from: data)
  }()
}

struct CampusCamera: Equatable {
  var x: Double = 0
  var z: Double = 0
  var scale: Double = 850
  var bearing: Double = -22
  var pitch: Double = 32
  var compassBearing: Int {
    Int((atan2(sin(bearing * .pi / 180), cos(bearing * .pi / 180)) * 180 / .pi).rounded())
  }
  mutating func faceNorth() { bearing = (bearing / 360).rounded() * 360 }
  mutating func constrain(mode: CampusMapMode, fit: Double, minScaleDivisor: Double = 10) {
    x = min(600, max(-600, x))
    z = min(870, max(-870, z))
    scale = min(fit * 1.5, max(fit / minScaleDivisor, scale))
    pitch = min(mode.maximumPitch, max(0, pitch))
  }
}

struct CampusAtlas: UIViewRepresentable {
  let places: [CampusPlace]
  let selected: String?
  let mode: CampusMapMode
  var isDark: Bool = false
  var indoorFloorLevel: Int? = nil
  var selectedRoomID: String? = nil
  let reset: Int
  let zoomCommand: Int
  let northCommand: Int
  let pitchCommand: Int
  let onSelect: (CampusPlace) -> Void
  var onSelectRoom: ((CampusSceneData.IndoorPlan.Space?) -> Void)? = nil
  func makeUIView(context: Context) -> AtlasMapView { AtlasMapView() }
  func updateUIView(_ view: AtlasMapView, context: Context) {
    view.onSelect = onSelect
    view.onSelectRoom = onSelectRoom
    view.configure(
      places, selected: selected, mode: mode, isDark: isDark,
      indoorFloorLevel: indoorFloorLevel, selectedRoomID: selectedRoomID,
      reset: reset, zoom: zoomCommand, north: northCommand, pitch: pitchCommand)
  }
  static func dismantleUIView(_ view: AtlasMapView, coordinator: ()) { view.stopMotion() }
}

enum CampusMapPalette {
  static let lightBackground = UIColor(campusHex: "#f0eee5")
  static let darkBackground = UIColor(campusHex: "#141916")
  private static let darkHexMap: [String: String] = [
    "#f0eee5": "#141916",
    "#e3dfd6": "#1c231f",
    "#e4e9d4": "#1a241e",
    "#e5ddc8": "#252c28",
    "#d5d6c7": "#252c28",
    "#e2daca": "#232925",
    "#c1d7ac": "#243829",
    "#cbdcb8": "#29402e",
    "#a3d2d8": "#1d3c47",
    "#82b3ac": "#234542",
    "#d8a185": "#5b4136",
    "#cb927e": "#5c3932",
    "#bb675b": "#633630",
    "#8cae8d": "#253f2a",
    "#a0bb81": "#2c472c",
    "#84b078": "#26422a",
    "#a9c696": "#325236",
    "#91b980": "#2e4e32",
    "#fffdf4": "#343e38",
    "#fffbed": "#8fa195",
    "#b2ada0": "#474e48",
    "#ede3cc": "#4a483f",
    "#dfb58e": "#664c38",
    "#e8c990": "#695637",
    "#c5cddb": "#434e61",
    "#e4b89e": "#684b3e",
    "#d6d8cf": "#474d49",
    "#eee8da": "#524f46",
    "#cfbea5": "#594c3d",
    "#e9deca": "#595143",
    "#c58566": "#6b4333",
    "#9f6e54": "#5a3b2c",
  ]
  static func darkColor(for hex: String) -> UIColor {
    if let mapped = darkHexMap[hex.lowercased()] {
      return UIColor(campusHex: mapped)
    }
    let rgb = UInt32(hex.dropFirst(), radix: 16) ?? 0x808080
    let r = Double((rgb >> 16) & 255) / 255
    let g = Double((rgb >> 8) & 255) / 255
    let b = Double(rgb & 255) / 255
    let luma = 0.299 * r + 0.587 * g + 0.114 * b
    let dr = min(1, max(0, (luma + (r - luma) * 0.85) * 0.45 + 0.05))
    let dg = min(1, max(0, (luma + (g - luma) * 0.85) * 0.47 + 0.06))
    let db = min(1, max(0, (luma + (b - luma) * 0.85) * 0.48 + 0.06))
    return UIColor(red: dr, green: dg, blue: db, alpha: 1)
  }
  static func selectionEmission(dark: Bool) -> UIColor {
    dark
      ? UIColor(red: 0.18, green: 0.34, blue: 0.22, alpha: 1)
      : UIColor(red: 0.12, green: 0.20, blue: 0.08, alpha: 1)
  }
  static func labelText(dark: Bool) -> UIColor {
    dark ? UIColor(campusHex: "#e4ece6") : UIColor(campusHex: "#465348")
  }
  static func labelBackground(dark: Bool) -> UIColor {
    dark
      ? UIColor(campusHex: "#1b231e").withAlphaComponent(0.90)
      : UIColor(campusHex: "#fffdf4").withAlphaComponent(0.88)
  }
  static func indoorDeck(dark: Bool) -> UIColor { UIColor(campusHex: dark ? "#353b32" : "#ebe3d5") }
  static func indoorCorridor(dark: Bool) -> UIColor {
    UIColor(campusHex: dark ? "#4e4e40" : "#f8f1e5")
  }
  static func indoorWall(dark: Bool) -> UIColor { UIColor(campusHex: dark ? "#605c4b" : "#c9bca7") }
  static func indoorWallCap(dark: Bool) -> UIColor {
    UIColor(campusHex: dark ? "#8e8771" : "#fbf2de")
  }
  static func indoorShell(dark: Bool) -> UIColor { UIColor(campusHex: dark ? "#615b4c" : "#ded0b4") }
  static func indoorShellCap(dark: Bool) -> UIColor {
    UIColor(campusHex: dark ? "#8c8067" : "#f2e6cc")
  }
  static func indoorSection(dark: Bool) -> UIColor {
    UIColor(campusHex: dark ? "#d4a263" : "#b8844c")
  }
  static func indoorFrame(dark: Bool) -> UIColor { UIColor(campusHex: dark ? "#aaa084" : "#9b896f") }
  static func indoorHighlight(dark: Bool) -> UIColor {
    UIColor(campusHex: dark ? "#609a72" : "#78ac85")
  }
  static func indoorInk(dark: Bool) -> UIColor { UIColor(campusHex: dark ? "#f1f2e6" : "#29362e") }
  static func indoorHalo(dark: Bool) -> UIColor { UIColor(campusHex: dark ? "#202b24" : "#fffdf4") }
  static func indoorRoom(category: String, dark: Bool) -> UIColor {
    let light: [String: String] = [
      "classroom": "#c9dfba", "office": "#cbdadf", "meeting": "#e2d3e7", "hall": "#e9dbc4",
      "service": "#efdcad", "elevator": "#c8d3d3", "stair": "#e5cea9", "restroom": "#bededa",
      "storage": "#dcd4c8", "other": "#dcdad0",
    ]
    let darkMap: [String: String] = [
      "classroom": "#385744", "office": "#354d55", "meeting": "#51455b", "hall": "#55503d",
      "service": "#5c4d35", "elevator": "#3e5052", "stair": "#544632", "restroom": "#34534f",
      "storage": "#45463d", "other": "#414742",
    ]
    let hex = (dark ? darkMap[category] : light[category]) ?? (dark ? "#414742" : "#dcdad0")
    return UIColor(campusHex: hex)
  }
}

final class AtlasMapView: UIView, UIGestureRecognizerDelegate {
  private let sceneView = SCNView()
  private let cameraNode = SCNNode()
  private let ambientLight = SCNLight()
  private let sunLight = SCNLight()
  private let overview = SCNNode()
  private let experimental = SCNNode()
  private let indoorNode = SCNNode()
  private var themedMaterials: [(material: SCNMaterial, light: UIColor, dark: UIColor)] = []
  private var buildings: [(SCNNode, Double)] = []
  private var placeNodes: [String: [SCNNode]] = [:]
  private var overviewPlaceNodes: [String: [SCNNode]] = [:]
  private var buttons: [String: CampusPlaceLabel] = [:]
  private var places: [CampusPlace] = []
  private(set) var camera = CampusCamera()
  private(set) var mode: CampusMapMode = .overview
  private(set) var isDark: Bool = false
  private var selectedID: String?
  private var indoorFloorLevel: Int?
  private var selectedRoomID: String?
  private var activeIndoorPlan: CampusSceneData.IndoorPlan?
  private var activeIndoorFloor: CampusSceneData.IndoorPlan.Floor?
  private var indoorRenderedKey: String?
  private var indoorExteriorWalls:
    [(
      node: SCNNode, normal: SIMD2<Float>, sideMaterial: SCNMaterial, capMaterial: SCNMaterial,
      fullHeight: Float, cutHeight: Float, baseY: Float
    )] = []
  private var indoorRoomMaterials: [String: (material: SCNMaterial, category: String)] = [:]
  private var indoorLabels:
    [(
      label: UILabel, worldPos: SIMD3<Float>, ring: [[Double]], priority: Int, isCorridor: Bool
    )] = []
  private var commands = [0, 0, 0, 0]
  private var previousSize = CGSize.zero
  private var isOverview = true
  private var displayLink: CADisplayLink?
  private var animation:
    (from: CampusCamera, to: CampusCamera, start: CFTimeInterval, duration: Double)?
  private var velocity = CGPoint.zero
  private var lastTick: CFTimeInterval = 0
  private var panAnchor: CGPoint?
  private var fitScale: Double = 850
  var onSelect: ((CampusPlace) -> Void)?
  var onSelectRoom: ((CampusSceneData.IndoorPlan.Space?) -> Void)?
  private lazy var pan = UIPanGestureRecognizer(target: self, action: #selector(handlePan))
  private lazy var twoFingerPan = UIPanGestureRecognizer(
    target: self, action: #selector(handleTwoFingerPan))
  private lazy var pinch = UIPinchGestureRecognizer(target: self, action: #selector(handlePinch))
  private lazy var rotation = UIRotationGestureRecognizer(
    target: self, action: #selector(handleRotation))
  private lazy var tilt = CampusTiltGestureRecognizer(target: self, action: #selector(handleTilt))
  private lazy var doubleTap = UITapGestureRecognizer(
    target: self, action: #selector(handleDoubleTap))
  private lazy var twoFingerTap = UITapGestureRecognizer(
    target: self, action: #selector(handleTwoFingerTap))
  private lazy var tap = UITapGestureRecognizer(target: self, action: #selector(handleTap))

  override init(frame: CGRect) {
    super.init(frame: frame)
    clipsToBounds = true
    isMultipleTouchEnabled = true
    accessibilityIdentifier = "campus-atlas"
    let scene = SCNScene()
    scene.background.contents = CampusMapPalette.lightBackground
    sceneView.scene = scene
    sceneView.antialiasingMode = .multisampling4X
    sceneView.isUserInteractionEnabled = false
    sceneView.isAccessibilityElement = false
    sceneView.accessibilityElementsHidden = true
    addSubview(sceneView)
    cameraNode.camera = SCNCamera()
    cameraNode.camera?.usesOrthographicProjection = true
    cameraNode.camera?.zNear = 1
    cameraNode.camera?.zFar = 10000
    scene.rootNode.addChildNode(cameraNode)
    sceneView.pointOfView = cameraNode
    let ambient = SCNNode()
    ambientLight.type = .ambient
    ambientLight.intensity = 750
    ambient.light = ambientLight
    scene.rootNode.addChildNode(ambient)
    let sun = SCNNode()
    sunLight.type = .directional
    sunLight.intensity = 450
    sun.light = sunLight
    sun.eulerAngles = SCNVector3(-0.7, -0.5, 0)
    scene.rootNode.addChildNode(sun)
    scene.rootNode.addChildNode(overview)
    scene.rootNode.addChildNode(experimental)
    scene.rootNode.addChildNode(indoorNode)
    if let data = CampusSceneData.bundled {
      buildShapes(data.overview, into: overview, simple: true)
      buildShapes(data.experimental, into: experimental, simple: false)
      for mesh in data.meshes { buildMesh(mesh) }
    } else {
      let message = UILabel()
      message.text = "地图加载失败，请重新打开校园地图"
      message.textColor = .secondaryLabel
      message.numberOfLines = 0
      message.textAlignment = .center
      message.frame = bounds
      message.autoresizingMask = [.flexibleWidth, .flexibleHeight]
      addSubview(message)
    }
    pan.maximumNumberOfTouches = 1
    twoFingerPan.minimumNumberOfTouches = 2
    twoFingerPan.maximumNumberOfTouches = 2
    doubleTap.numberOfTapsRequired = 2
    twoFingerTap.numberOfTouchesRequired = 2
    tap.require(toFail: doubleTap)
    tap.require(toFail: twoFingerTap)
    for gesture in [pan, twoFingerPan, pinch, rotation, tilt, doubleTap, twoFingerTap, tap] {
      gesture.delegate = self
      addGestureRecognizer(gesture)
    }
    accessibilityCustomActions = [
      UIAccessibilityCustomAction(
        name: "放大地图",
        actionHandler: { [weak self] _ in
          self?.zoom(1.5)
          return true
        }),
      UIAccessibilityCustomAction(
        name: "缩小地图",
        actionHandler: { [weak self] _ in
          self?.zoom(1 / 1.5)
          return true
        }),
      UIAccessibilityCustomAction(
        name: "朝北查看",
        actionHandler: { [weak self] _ in
          self?.north()
          return true
        }),
      UIAccessibilityCustomAction(
        name: "调整地图俯仰",
        actionHandler: { [weak self] _ in
          self?.changePitch()
          return true
        }),
    ]
  }
  required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

  private func material(_ color: String, flat: Bool) -> SCNMaterial {
    let material = SCNMaterial()
    let light = UIColor(campusHex: color)
    let dark = CampusMapPalette.darkColor(for: color)
    material.diffuse.contents = isDark ? dark : light
    material.lightingModel = flat ? .constant : .lambert
    material.isDoubleSided = true
    themedMaterials.append((material, light, dark))
    return material
  }
  private func styleLabel(_ button: CampusPlaceLabel, selected: Bool) {
    button.textColor = CampusMapPalette.labelText(dark: isDark)
    button.backgroundColor = CampusMapPalette.labelBackground(dark: isDark)
    if selected {
      button.layer.borderWidth = 2
      button.layer.borderColor =
        isDark ? UIColor(campusHex: "#7ed69a").cgColor : tintColor.cgColor
    } else {
      button.layer.borderWidth = isDark ? 0.5 : 0
      button.layer.borderColor = UIColor.white.withAlphaComponent(0.16).cgColor
    }
  }
  private func applySelectionEmission() {
    let highlight = CampusMapPalette.selectionEmission(dark: isDark)
    for (id, nodes) in placeNodes {
      for node in nodes {
        node.geometry?.firstMaterial?.emission.contents =
          id == selectedID ? highlight : UIColor.black
      }
    }
  }
  private func applyAppearance(isDark: Bool) {
    self.isDark = isDark
    SCNTransaction.begin()
    SCNTransaction.disableActions = true
    sceneView.scene?.background.contents =
      isDark ? CampusMapPalette.darkBackground : CampusMapPalette.lightBackground
    ambientLight.intensity = isDark ? 680 : 750
    ambientLight.color =
      isDark ? UIColor(red: 0.90, green: 0.94, blue: 0.98, alpha: 1) : UIColor.white
    sunLight.intensity = isDark ? 520 : 450
    sunLight.color = isDark ? UIColor(red: 0.88, green: 0.93, blue: 1.0, alpha: 1) : UIColor.white
    for entry in themedMaterials {
      entry.material.diffuse.contents = isDark ? entry.dark : entry.light
    }
    applySelectionEmission()
    SCNTransaction.commit()
    for (id, button) in buttons {
      styleLabel(button, selected: id == selectedID)
    }
    indoorRenderedKey = nil
    rebuildIndoorIfNeeded()
    sceneView.setNeedsDisplay()
  }
  private func register(_ node: SCNNode, place: String?, isOverview: Bool = false) {
    node.name = place
    if let place {
      placeNodes[place, default: []].append(node)
      if isOverview { overviewPlaceNodes[place, default: []].append(node) }
    }
  }
  private func buildShapes(_ shapes: [CampusSceneData.Shape], into root: SCNNode, simple: Bool) {
    for shape in shapes {
      let path = UIBezierPath()
      path.usesEvenOddFillRule = true
      for ring in shape.rings {
        for (i, p) in ring.enumerated() {
          let point = CGPoint(x: p[0] - 500, y: 770 - p[1])
          if i == 0 { path.move(to: point) } else { path.addLine(to: point) }
        }
        if !shape.line { path.close() }
      }
      let outline =
        shape.line
        ? UIBezierPath(
          cgPath: path.cgPath.copy(
            strokingWithWidth: shape.width,
            lineCap: .round, lineJoin: .round, miterLimit: 2)) : path
      let geometry = SCNShape(path: outline, extrusionDepth: shape.height)
      geometry.materials = [material(shape.color, flat: !shape.building)]
      let node = SCNNode(geometry: geometry)
      node.eulerAngles.x = -.pi / 2
      // SCNShape extrudes symmetrically around its local Z origin.
      node.position.y = Float(shape.base + shape.height / 2)
      root.addChildNode(node)
      register(node, place: shape.place, isOverview: simple && shape.building)
      if simple && shape.building { buildings.append((node, shape.height)) }
    }
  }
  private func buildMesh(_ mesh: CampusSceneData.Mesh) {
    var vertices: [SCNVector3] = []
    for i in stride(from: 0, to: mesh.vertices.count, by: 3) {
      vertices.append(
        SCNVector3(mesh.vertices[i] - 500, mesh.vertices[i + 1], mesh.vertices[i + 2] - 770))
    }
    var normals: [SCNVector3] = []
    for i in stride(from: 0, to: vertices.count, by: 3) {
      let a = vertices[i]
      let b = vertices[i + 1]
      let c = vertices[i + 2]
      let u = SIMD3<Float>(b.x - a.x, b.y - a.y, b.z - a.z)
      let v = SIMD3<Float>(c.x - a.x, c.y - a.y, c.z - a.z)
      let cross = simd_cross(u, v)
      let normal = simd_length(cross) > 0.00001 ? simd_normalize(cross) : SIMD3<Float>(0, 1, 0)
      normals.append(contentsOf: Array(repeating: SCNVector3(normal), count: 3))
    }
    let indices = Array(0..<Int32(vertices.count))
    let geometry = SCNGeometry(
      sources: [SCNGeometrySource(vertices: vertices), SCNGeometrySource(normals: normals)],
      elements: [SCNGeometryElement(indices: indices, primitiveType: .triangles)])
    geometry.materials = [material(mesh.color, flat: false)]
    let node = SCNNode(geometry: geometry)
    experimental.addChildNode(node)
    register(node, place: mesh.place)
  }

  override func layoutSubviews() {
    super.layoutSubviews()
    sceneView.frame = bounds
    guard bounds.size != previousSize, bounds.width > 0, bounds.height > 0 else { return }
    previousSize = bounds.size
    // Fit all four corners at the initial bearing, allowing space for controls.
    let bearing = mode.initialBearing * .pi / 180
    let w = abs(cos(bearing)) * 1000 + abs(sin(bearing)) * 1540
    let h =
      (abs(sin(bearing)) * 1000 + abs(cos(bearing)) * 1540) * cos(mode.initialPitch * .pi / 180)
    fitScale = max(h, w * Double(bounds.height / bounds.width)) * 0.58
    if isOverview { camera.scale = fitScale }
    render()
  }

  func configure(
    _ places: [CampusPlace], selected: String?, mode: CampusMapMode, isDark: Bool = false,
    indoorFloorLevel: Int? = nil, selectedRoomID: String? = nil,
    reset: Int, zoom: Int, north: Int, pitch: Int
  ) {
    if self.isDark != isDark {
      applyAppearance(isDark: isDark)
    }
    if self.places != places {
      for button in buttons.values { button.removeFromSuperview() }
      buttons.removeAll()
      self.places = places
      for place in places {
        let button = CampusPlaceLabel()
        button.isAccessibilityElement = true
        button.text = place.name
        button.textAlignment = .center
        button.font = .systemFont(ofSize: 11, weight: .semibold)
        button.layer.cornerRadius = 6
        button.clipsToBounds = true
        styleLabel(button, selected: place.id == selected)
        button.accessibilityLabel = "\(place.name)，\(place.categoryName)，\(place.summary)"
        button.onActivate = { [weak self] in self?.onSelect?(place) }
        addSubview(button)
        buttons[place.id] = button
      }
    }
    let wasIndoor = activeIndoorPlan != nil
    let modeChanged = self.mode != mode
    if modeChanged {
      stopMotion()
      self.mode = mode
      camera.pitch = mode.initialPitch
      isOverview = false
    }
    overview.isHidden = mode == .experimental
    experimental.isHidden = mode != .experimental
    tilt.isEnabled = mode != .flat
    if modeChanged {
      for (node, height) in buildings {
        (node.geometry as? SCNShape)?.extrusionDepth = mode == .flat ? 0 : height
        node.position.y = mode == .flat ? 1 : Float(height / 2 + 1)
      }
    }
    let selectionChanged = selectedID != selected
    if selectionChanged {
      selectedID = selected
      applySelectionEmission()
    }
    self.indoorFloorLevel = indoorFloorLevel
    if self.selectedRoomID != selectedRoomID {
      self.selectedRoomID = selectedRoomID
      applyIndoorRoomHighlight()
    }
    updateActiveIndoorState()
    if selectionChanged {
      if let plan = activeIndoorPlan {
        focusIndoor(plan)
      } else if let place = places.first(where: { $0.id == selected }) {
        focus(place)
      } else if wasIndoor && commands[0] == reset {
        var target = camera
        target.pitch = mode.initialPitch
        animate(to: target, duration: 0.36)
      }
    } else if modeChanged, let plan = activeIndoorPlan {
      focusIndoor(plan, duration: 0.45)
    }
    let next = [reset, zoom, north, pitch]
    if commands[0] != reset {
      isOverview = true
      var target = CampusCamera()
      target.bearing = mode.initialBearing
      target.pitch = mode.initialPitch
      target.scale = fitScale
      animate(to: target)
    }
    if commands[1] != zoom { self.zoom(zoom > commands[1] ? 1.35 : 1 / 1.35) }
    if commands[2] != north { self.north() }
    if commands[3] != pitch { changePitch() }
    commands = next
    render()
  }

  private func updateActiveIndoorState() {
    let nextPlan =
      (selectedID != nil && mode != .experimental)
      ? CampusSceneData.bundled?.indoors?[selectedID!] : nil
    let nextFloor =
      nextPlan.flatMap { plan in
        plan.floors.first(where: { $0.level == indoorFloorLevel }) ?? plan.lowestFloor
      }
    activeIndoorPlan = nextPlan
    activeIndoorFloor = nextFloor
    for (id, nodes) in overviewPlaceNodes {
      let hide = id == nextPlan?.placeId
      for node in nodes { node.isHidden = hide }
    }
    rebuildIndoorIfNeeded()
  }

  private func clearIndoorScene() {
    indoorNode.childNodes.forEach { $0.removeFromParentNode() }
    indoorExteriorWalls.removeAll()
    indoorRoomMaterials.removeAll()
    for entry in indoorLabels { entry.label.removeFromSuperview() }
    indoorLabels.removeAll()
  }

  private func indoorMaterial(_ color: UIColor, flat: Bool) -> SCNMaterial {
    let mat = SCNMaterial()
    mat.diffuse.contents = color
    mat.lightingModel = flat ? .constant : .lambert
    mat.isDoubleSided = true
    return mat
  }

  private func polygonPath(_ ring: [[Double]]) -> UIBezierPath {
    let path = UIBezierPath()
    path.usesEvenOddFillRule = true
    for (i, p) in ring.enumerated() {
      let pt = CGPoint(x: p[0] - 500, y: 770 - p[1])
      if i == 0 { path.move(to: pt) } else { path.addLine(to: pt) }
    }
    path.close()
    return path
  }

  private func signedArea2D(_ ring: [[Double]]) -> Double {
    guard ring.count >= 3 else { return 0 }
    var sum = 0.0
    for i in ring.indices {
      let a = ring[i]
      let b = ring[(i + 1) % ring.count]
      sum += a[0] * b[1] - b[0] * a[1]
    }
    return sum * 0.5
  }

  private func rebuildIndoorIfNeeded() {
    guard let plan = activeIndoorPlan, let floor = activeIndoorFloor else {
      if indoorRenderedKey != nil {
        indoorRenderedKey = nil
        clearIndoorScene()
      }
      return
    }
    let key = "\(plan.placeId)-\(floor.level)-\(mode.rawValue)-\(isDark)"
    guard indoorRenderedKey != key else { return }
    indoorRenderedKey = key
    clearIndoorScene()

    let is2D = mode == .flat
    let baseY: Float = is2D ? 1.0 : Float(max(0, floor.level - 1)) * Float(plan.floorHeight)
    let deckMat = indoorMaterial(CampusMapPalette.indoorDeck(dark: isDark), flat: true)
    let corridorMat = indoorMaterial(CampusMapPalette.indoorCorridor(dark: isDark), flat: true)
    let wallMat = indoorMaterial(CampusMapPalette.indoorWall(dark: isDark), flat: is2D)
    let wallCapMat = indoorMaterial(CampusMapPalette.indoorWallCap(dark: isDark), flat: true)
    let frameMat = indoorMaterial(CampusMapPalette.indoorFrame(dark: isDark), flat: true)
    let shellMat = indoorMaterial(CampusMapPalette.indoorShell(dark: isDark), flat: false)

    // 1. Lower storeys plinth in 2.5D so higher floors clearly sit above lower levels
    if !is2D && floor.level > 1 {
      let outlinePath = polygonPath(floor.outline)
      let storeyH = Float(plan.floorHeight)
      for s in 0..<(floor.level - 1) {
        let lowerY = Float(s) * storeyH
        let bodyH = max(0.2, storeyH - 0.35)
        let bodyGeo = SCNShape(path: outlinePath, extrusionDepth: CGFloat(bodyH))
        bodyGeo.materials = [shellMat]
        let bodyNode = SCNNode(geometry: bodyGeo)
        bodyNode.eulerAngles.x = -.pi / 2
        bodyNode.position.y = lowerY + bodyH / 2
        indoorNode.addChildNode(bodyNode)

        let bandGeo = SCNShape(path: outlinePath, extrusionDepth: 0.35)
        bandGeo.materials = [wallMat]
        let bandNode = SCNNode(geometry: bandGeo)
        bandNode.eulerAngles.x = -.pi / 2
        bandNode.position.y = lowerY + bodyH + 0.175
        indoorNode.addChildNode(bandNode)
      }
    }

    // 2. Active floor deck
    let deckGeo = SCNShape(path: polygonPath(floor.outline), extrusionDepth: 0.16)
    deckGeo.materials = [deckMat]
    let deckNode = SCNNode(geometry: deckGeo)
    deckNode.eulerAngles.x = -.pi / 2
    deckNode.position.y = baseY + 0.08
    indoorNode.addChildNode(deckNode)

    // 3. Corridors
    for corridor in floor.corridors {
      let geo = SCNShape(path: polygonPath(corridor.ring), extrusionDepth: 0.08)
      geo.materials = [corridorMat]
      let node = SCNNode(geometry: geo)
      node.eulerAngles.x = -.pi / 2
      node.position.y = baseY + 0.20
      indoorNode.addChildNode(node)
    }

    // 4. Rooms + partition walls
    let partitionH = Float(plan.wallHeight)
    let wallThick: Float = is2D ? 0.32 : 0.42
    for (idx, space) in floor.spaces.enumerated() {
      let color =
        space.id == selectedRoomID
        ? CampusMapPalette.indoorHighlight(dark: isDark)
        : CampusMapPalette.indoorRoom(category: space.category, dark: isDark)
      let roomMat = indoorMaterial(color, flat: true)
      indoorRoomMaterials[space.id] = (roomMat, space.category)
      let geo = SCNShape(path: polygonPath(space.ring), extrusionDepth: 0.06)
      geo.materials = [roomMat]
      let node = SCNNode(geometry: geo)
      node.eulerAngles.x = -.pi / 2
      node.position.y = baseY + 0.28 + Float(idx) * 0.002
      indoorNode.addChildNode(node)

      // Room partition edges
      let ring = space.ring
      for i in ring.indices {
        let a = ring[i]
        let b = ring[(i + 1) % ring.count]
        let ax = Float(a[0] - 500)
        let az = Float(a[1] - 770)
        let bx = Float(b[0] - 500)
        let bz = Float(b[1] - 770)
        let dx = bx - ax
        let dz = bz - az
        let len = hypot(dx, dz)
        guard len > 0.1 else { continue }
        let h: Float = is2D ? 0.14 : partitionH
        let box = SCNBox(
          width: CGFloat(len + wallThick * 0.5), height: CGFloat(h),
          length: CGFloat(wallThick), chamferRadius: 0)
        // SCNBox face order: front, right, back, left, top, bottom
        box.materials = is2D ? [wallMat] : [wallMat, wallMat, wallMat, wallMat, wallCapMat, wallMat]
        let seg = SCNNode(geometry: box)
        seg.position = SCNVector3((ax + bx) * 0.5, baseY + 0.24 + h * 0.5, (az + bz) * 0.5)
        seg.eulerAngles.y = -atan2(dz, dx)
        indoorNode.addChildNode(seg)
      }
    }

    // 5. Exterior shell walls (dynamic view-dependent cutaway in 2.5D, crisp outline in 2D)
    let outline = floor.outline
    // Screen/scene Y points south (+Z), X points east (+X).
    // For clockwise ring in (x, z) (positive signedArea), outward normal of edge (dx, dz) is (dz, -dx).
    let winding: Float = signedArea2D(outline) >= 0 ? 1 : -1
    let shellThick: Float = is2D ? 0.55 : 0.78
    let fullH = Float(plan.shellHeight)
    let cutH = Float(plan.shellCutHeight)
    for i in outline.indices {
      let a = outline[i]
      let b = outline[(i + 1) % outline.count]
      let ax = Float(a[0] - 500)
      let az = Float(a[1] - 770)
      let bx = Float(b[0] - 500)
      let bz = Float(b[1] - 770)
      let dx = bx - ax
      let dz = bz - az
      let len = hypot(dx, dz)
      guard len > 0.1 else { continue }
      if is2D {
        let box = SCNBox(
          width: CGFloat(len + shellThick), height: 0.22, length: CGFloat(shellThick),
          chamferRadius: 0)
        box.materials = [frameMat]
        let seg = SCNNode(geometry: box)
        seg.position = SCNVector3((ax + bx) * 0.5, baseY + 0.34, (az + bz) * 0.5)
        seg.eulerAngles.y = -atan2(dz, dx)
        indoorNode.addChildNode(seg)
      } else {
        let nx = winding * dz / len
        let nz = -winding * dx / len
        let sideM = indoorMaterial(CampusMapPalette.indoorShell(dark: isDark), flat: false)
        let capM = indoorMaterial(CampusMapPalette.indoorShellCap(dark: isDark), flat: true)
        let box = SCNBox(
          width: CGFloat(len + shellThick), height: 1.0, length: CGFloat(shellThick),
          chamferRadius: 0)
        box.materials = [sideM, sideM, sideM, sideM, capM, sideM]
        let seg = SCNNode(geometry: box)
        seg.position = SCNVector3((ax + bx) * 0.5, baseY + fullH * 0.5, (az + bz) * 0.5)
        seg.eulerAngles.y = -atan2(dz, dx)
        indoorNode.addChildNode(seg)
        indoorExteriorWalls.append(
          (seg, SIMD2<Float>(nx, nz), sideM, capM, fullH, cutH, baseY))
      }
    }

    // 6. Indoor room & corridor labels
    let priorityOrder = [
      "classroom", "office", "meeting", "hall", "service", "elevator", "stair", "restroom",
      "storage", "other",
    ]
    let labelY = baseY + (is2D ? 0.6 : 0.9)
    let ink = CampusMapPalette.indoorInk(dark: isDark)
    let halo = CampusMapPalette.indoorHalo(dark: isDark).withAlphaComponent(0.86)
    for space in floor.spaces {
      guard space.anchor.count >= 2 else { continue }
      let lbl = UILabel()
      lbl.text = space.displayName
      lbl.font = .systemFont(ofSize: 10, weight: .semibold)
      lbl.textColor = ink
      lbl.backgroundColor = halo
      lbl.textAlignment = .center
      lbl.layer.cornerRadius = 4
      lbl.clipsToBounds = true
      lbl.isUserInteractionEnabled = false
      lbl.isHidden = true
      addSubview(lbl)
      let prio = priorityOrder.firstIndex(of: space.category) ?? priorityOrder.count
      let pos = SIMD3<Float>(Float(space.anchor[0] - 500), labelY, Float(space.anchor[1] - 770))
      indoorLabels.append((lbl, pos, space.ring, prio, false))
    }
    for corridor in floor.corridors {
      guard corridor.anchor.count >= 2 else { continue }
      let lbl = UILabel()
      lbl.text = corridor.name.replacingOccurrences(of: "（走廊）", with: "")
      lbl.font = .systemFont(ofSize: 9, weight: .medium)
      lbl.textColor = ink.withAlphaComponent(0.78)
      lbl.backgroundColor = halo.withAlphaComponent(0.75)
      lbl.textAlignment = .center
      lbl.layer.cornerRadius = 3
      lbl.clipsToBounds = true
      lbl.isUserInteractionEnabled = false
      lbl.isHidden = true
      addSubview(lbl)
      let pos = SIMD3<Float>(
        Float(corridor.anchor[0] - 500), labelY, Float(corridor.anchor[1] - 770))
      indoorLabels.append((lbl, pos, corridor.ring, priorityOrder.count + 1, true))
    }
    indoorLabels.sort { $0.priority < $1.priority }
  }

  private func applyIndoorRoomHighlight() {
    for (id, entry) in indoorRoomMaterials {
      entry.material.diffuse.contents =
        id == selectedRoomID
        ? CampusMapPalette.indoorHighlight(dark: isDark)
        : CampusMapPalette.indoorRoom(category: entry.category, dark: isDark)
    }
    sceneView.setNeedsDisplay()
  }

  private func updateIndoorCutaway(cameraOffset: SIMD3<Float>) {
    guard !indoorExteriorWalls.isEmpty else { return }
    let horizontal = SIMD2<Float>(cameraOffset.x, cameraOffset.z)
    let len = simd_length(horizontal)
    guard len > 0.001 else { return }
    let toCamera = horizontal / len
    let capDefault = CampusMapPalette.indoorShellCap(dark: isDark)
    let capSection = CampusMapPalette.indoorSection(dark: isDark)
    for wall in indoorExteriorWalls {
      let d = simd_dot(wall.normal, toCamera)
      let t = min(1, max(0, (d + 0.08) / 0.30))
      let cut = t * t * (3 - 2 * t)
      let h = wall.fullHeight + (wall.cutHeight - wall.fullHeight) * cut
      wall.node.scale = SCNVector3(1, h, 1)
      wall.node.position.y = wall.baseY + h * 0.5
      wall.capMaterial.diffuse.contents = cut > 0.45 ? capSection : capDefault
    }
  }

  private func updateIndoorLabels() {
    guard !indoorLabels.isEmpty else { return }
    var occupied: [CGRect] = []
    for entry in indoorLabels {
      let pt = project(entry.worldPos)
      guard bounds.contains(pt) else {
        entry.label.isHidden = true
        continue
      }
      // Estimate projected room span so tiny rooms don't crowd zoomed-out views
      var minX = CGFloat.greatestFiniteMagnitude
      var maxX = -CGFloat.greatestFiniteMagnitude
      var minY = CGFloat.greatestFiniteMagnitude
      var maxY = -CGFloat.greatestFiniteMagnitude
      for p in entry.ring {
        let sp = project(
          SIMD3<Float>(Float(p[0] - 500), entry.worldPos.y, Float(p[1] - 770)))
        minX = min(minX, sp.x)
        maxX = max(maxX, sp.x)
        minY = min(minY, sp.y)
        maxY = max(maxY, sp.y)
      }
      let spanW = maxX - minX
      let spanH = maxY - minY
      if spanW < 18 || spanH < 12 {
        entry.label.isHidden = true
        continue
      }
      let size = entry.label.sizeThatFits(CGSize(width: 140, height: 22))
      let w = size.width + 8
      let h = size.height + 3
      let frame = CGRect(x: pt.x - w / 2, y: pt.y - h / 2, width: w, height: h)
      let fitsBounds = bounds.insetBy(dx: 8, dy: 8).contains(frame)
      let overlaps = occupied.contains { $0.intersects(frame.insetBy(dx: -3, dy: -2)) }
      if !fitsBounds || overlaps {
        entry.label.isHidden = true
      } else {
        entry.label.frame = frame
        entry.label.isHidden = false
        occupied.append(frame)
      }
    }
  }

  private func render() {
    guard bounds.height > 0 else { return }
    camera.constrain(mode: mode, fit: fitScale, minScaleDivisor: activeIndoorPlan != nil ? 24 : 10)
    SCNTransaction.begin()
    SCNTransaction.disableActions = true
    cameraNode.eulerAngles = SCNVector3(
      Float((camera.pitch - 90) * .pi / 180), Float(-camera.bearing * .pi / 180), 0)
    let offset = cameraNode.simdOrientation.act(SIMD3<Float>(0, 0, 4000))
    cameraNode.simdPosition = SIMD3<Float>(Float(camera.x), 0, Float(camera.z)) + offset
    updateIndoorCutaway(cameraOffset: offset)
    // Use an explicit vertical frustum shared with label projection and ground picking.
    let halfWidth = camera.scale * Double(bounds.width / bounds.height)
    var projection = SCNMatrix4Identity
    projection.m11 = Float(1 / halfWidth)
    projection.m22 = Float(1 / camera.scale)
    projection.m33 = -1.0 / 9999.0
    projection.m43 = -1.0 / 9999.0
    cameraNode.camera?.projectionTransform = projection
    SCNTransaction.commit()
    sceneView.setNeedsDisplay()
    updateLabels()
    updateIndoorLabels()
    accessibilityValue =
      "\(mode.rawValue)，方位 \(camera.compassBearing)°，俯仰 \(Int(camera.pitch.rounded()))°，缩放 \(String(format: "%.2f", fitScale / camera.scale))"
  }
  private func updateLabels() {
    var occupied: [CGRect] = []
    let activeIndoorId = activeIndoorPlan?.placeId
    func priority(_ place: CampusPlace) -> Int {
      if place.id == selectedID { return 0 }
      return mode != .experimental && place.groundLabel == true ? 1 : 2
    }
    let sorted = places.sorted { priority($0) < priority($1) }
    for place in sorted {
      guard let button = buttons[place.id] else { continue }
      if place.id == activeIndoorId {
        button.isHidden = true
        continue
      }
      let atGround = mode == .flat || (mode == .overview && place.groundLabel == true)
      let labelHeight: Float = atGround ? 2 : 35
      let point = project(
        SIMD3<Float>(Float(place.x - 500), labelHeight, Float(place.y - 770)))
      let size = button.sizeThatFits(CGSize(width: 200, height: 30))
      let frame = CGRect(
        x: CGFloat(point.x) - (size.width + 12) / 2,
        y: CGFloat(point.y) - 14, width: size.width + 12, height: 28)
      let visible =
        bounds.intersects(frame)
        && !occupied.contains(where: { $0.intersects(frame.insetBy(dx: -4, dy: -3)) })
      button.isHidden = !visible
      button.frame = frame
      button.accessibilityTraits = place.id == selectedID ? [.button, .selected] : [.button]
      styleLabel(button, selected: place.id == selectedID)
      if visible { occupied.append(frame) }
    }
  }
  // Compute against the camera model, so gestures and labels do not lag a rendered frame.
  func project(_ world: SIMD3<Float>) -> CGPoint {
    let relative = world - SIMD3<Float>(Float(camera.x), 0, Float(camera.z))
    let local = cameraNode.simdOrientation.inverse.act(relative)
    let pixels = Double(bounds.height) / (2 * camera.scale)
    return CGPoint(
      x: bounds.midX + Double(local.x) * pixels,
      y: bounds.midY - Double(local.y) * pixels)
  }
  func ground(_ point: CGPoint, elevation: Float = 0) -> SIMD3<Float> {
    let units = Float(2 * camera.scale / Double(max(1, bounds.height)))
    let offset = SIMD3<Float>(
      Float(point.x - bounds.midX) * units,
      Float(bounds.midY - point.y) * units, 0)
    let origin = cameraNode.simdPosition + cameraNode.simdOrientation.act(offset)
    let direction = cameraNode.simdOrientation.act(SIMD3<Float>(0, 0, -1))
    return origin - direction * ((origin.y - elevation) / direction.y)
  }
  private var viewportCenter: CGPoint { CGPoint(x: bounds.midX, y: bounds.midY) }
  func transform(around pivot: CGPoint, scale: Double = 1, turn: Double = 0) {
    let before = ground(pivot)
    camera.scale /= scale
    camera.bearing += turn
    render()
    let after = ground(pivot)
    camera.x += Double(before.x - after.x)
    camera.z += Double(before.z - after.z)
    isOverview = false
    render()
  }
  private func move(by delta: CGPoint) {
    let before = ground(viewportCenter)
    let after = ground(CGPoint(x: viewportCenter.x + delta.x, y: viewportCenter.y + delta.y))
    camera.x += Double(before.x - after.x)
    camera.z += Double(before.z - after.z)
    isOverview = false
    render()
  }
  private func zoom(_ factor: Double) {
    stopMotion()
    var target = camera
    target.scale /= factor
    isOverview = false
    animate(to: target, duration: 0.26)
  }
  private func north() {
    var target = camera
    target.faceNorth()
    isOverview = false
    animate(to: target, duration: 0.4)
  }
  private func changePitch() {
    guard mode != .flat else { return }
    var target = camera
    target.pitch = camera.pitch < 20 ? mode.initialPitch : camera.pitch < 45 ? mode.maximumPitch : 0
    isOverview = false
    animate(to: target, duration: 0.4)
  }
  private func focus(_ place: CampusPlace) {
    var target = camera
    target.x = place.x - 500
    target.z = place.y - 770
    let bearing = camera.bearing * .pi / 180
    let w =
      abs(cos(bearing)) * (place.size + 120) + abs(sin(bearing)) * ((place.height ?? 40) + 120)
    let h =
      abs(sin(bearing)) * (place.size + 120) + abs(cos(bearing)) * ((place.height ?? 40) + 120)
    target.scale = max(
      fitScale / 3.5, max(h, w * Double(bounds.height / max(1, bounds.width))) * 0.75)
    // The medium detail sheet covers the lower part of the map.
    let offset = target.scale * 0.28 / cos(target.pitch * .pi / 180)
    target.x -= sin(bearing) * offset
    target.z += cos(bearing) * offset
    isOverview = false
    animate(to: target)
  }

  func stopMotion() {
    displayLink?.invalidate()
    displayLink = nil
    animation = nil
    velocity = .zero
  }
  private func animate(to target: CampusCamera, duration: Double = 0.65) {
    stopMotion()
    if UIAccessibility.isReduceMotionEnabled {
      camera = target
      render()
      return
    }
    animation = (camera, target, CACurrentMediaTime(), duration)
    startTicks()
  }
  private func startTicks() {
    guard displayLink == nil else { return }
    lastTick = CACurrentMediaTime()
    let link = CADisplayLink(target: self, selector: #selector(tick))
    link.add(to: .main, forMode: .common)
    displayLink = link
  }
  @objc private func tick(_ link: CADisplayLink) {
    if let animation {
      let t = min(1, (CACurrentMediaTime() - animation.start) / animation.duration)
      let eased = t * t * (3 - 2 * t)
      func blend(_ a: Double, _ b: Double) -> Double { a + (b - a) * eased }
      camera = CampusCamera(
        x: blend(animation.from.x, animation.to.x), z: blend(animation.from.z, animation.to.z),
        scale: blend(animation.from.scale, animation.to.scale),
        bearing: blend(animation.from.bearing, animation.to.bearing),
        pitch: blend(animation.from.pitch, animation.to.pitch))
      render()
      if t == 1 { stopMotion() }
    } else {
      let dt = min(0.05, max(0, link.timestamp - lastTick))
      lastTick = link.timestamp
      move(by: CGPoint(x: velocity.x * dt, y: velocity.y * dt))
      let decay = pow(0.05, dt)
      velocity.x *= decay
      velocity.y *= decay
      if hypot(velocity.x, velocity.y) < 8 { stopMotion() }
    }
  }
  @objc private func handlePan(_ gesture: UIPanGestureRecognizer) {
    switch gesture.state {
    case .began:
      stopMotion()
      panAnchor = gesture.location(in: self)
    case .changed:
      let point = gesture.location(in: self)
      if let anchor = panAnchor { move(by: CGPoint(x: point.x - anchor.x, y: point.y - anchor.y)) }
      panAnchor = point
    case .ended:
      panAnchor = nil
      if !UIAccessibility.isReduceMotionEnabled {
        velocity = gesture.velocity(in: self)
        startTicks()
      }
    case .cancelled, .failed: panAnchor = nil
    default: break
    }
  }
  @objc private func handleTwoFingerPan(_ gesture: UIPanGestureRecognizer) {
    if gesture.state == .began { stopMotion() }
    guard gesture.state == .changed else { return }
    let delta = gesture.translation(in: self)
    gesture.setTranslation(.zero, in: self)
    move(by: delta)
  }
  @objc private func handlePinch(_ gesture: UIPinchGestureRecognizer) {
    if gesture.state == .began { stopMotion() }
    guard gesture.state == .changed else { return }
    transform(around: gesture.location(in: self), scale: Double(gesture.scale))
    gesture.scale = 1
  }
  @objc private func handleRotation(_ gesture: UIRotationGestureRecognizer) {
    if gesture.state == .began { stopMotion() }
    guard gesture.state == .changed else { return }
    transform(around: gesture.location(in: self), turn: -Double(gesture.rotation) * 180 / .pi)
    gesture.rotation = 0
  }
  @objc private func handleTilt(_ gesture: CampusTiltGestureRecognizer) {
    if gesture.state == .began { stopMotion() }
    guard gesture.state == .changed else { return }
    camera.pitch -= Double(gesture.deltaY) * 0.25
    isOverview = false
    render()
  }
  @objc private func handleDoubleTap(_ gesture: UITapGestureRecognizer) {
    stopMotion()
    transform(around: gesture.location(in: self), scale: 1.7)
  }
  @objc private func handleTwoFingerTap(_ gesture: UITapGestureRecognizer) {
    stopMotion()
    transform(around: gesture.location(in: self), scale: 1 / 1.7)
  }
  private func focusIndoor(_ plan: CampusSceneData.IndoorPlan, duration: Double = 0.65) {
    guard plan.center.count >= 2, plan.span.count >= 2 else { return }
    var target = camera
    target.pitch = mode == .flat ? 0 : 45
    target.x = plan.center[0] - 500
    target.z = plan.center[1] - 770
    let bearing = target.bearing * .pi / 180
    let w = abs(cos(bearing)) * (plan.span[0] + 36) + abs(sin(bearing)) * (plan.span[1] + 36)
    let h = abs(sin(bearing)) * (plan.span[0] + 36) + abs(cos(bearing)) * (plan.span[1] + 36)
    let aspect = Double(bounds.height / max(1, bounds.width))
    let rawScale = max(h * 0.62, w * aspect * 0.68)
    target.scale = max(fitScale / 18, min(fitScale / 2.2, rawScale))
    // On compact screens keep the building slightly above the compact detail sheet
    if bounds.width < 760 {
      let cosPitch = max(0.45, cos(target.pitch * .pi / 180))
      let offset = target.scale * 0.16 / cosPitch
      target.x -= sin(bearing) * offset
      target.z += cos(bearing) * offset
    }
    isOverview = false
    animate(to: target, duration: duration)
  }

  private func pointInRing(_ x: Double, _ y: Double, ring: [[Double]]) -> Bool {
    guard ring.count >= 3 else { return false }
    var inside = false
    var j = ring.count - 1
    for i in ring.indices {
      let xi = ring[i][0]
      let yi = ring[i][1]
      let xj = ring[j][0]
      let yj = ring[j][1]
      if (yi > y) != (yj > y), x < (xj - xi) * (y - yi) / (yj - yi) + xi {
        inside.toggle()
      }
      j = i
    }
    return inside
  }

  @objc private func handleTap(_ gesture: UITapGestureRecognizer) {
    stopMotion()
    let point = gesture.location(in: self)
    if let plan = activeIndoorPlan, let floor = activeIndoorFloor {
      let floorY: Float = mode == .flat ? 1.0 : Float(max(0, floor.level - 1)) * Float(plan.floorHeight)
      let hitPos = ground(point, elevation: floorY)
      let sx = Double(hitPos.x) + 500
      let sy = Double(hitPos.z) + 770
      if let room = floor.spaces.first(where: { pointInRing(sx, sy, ring: $0.ring) }) {
        selectedRoomID = room.id
        applyIndoorRoomHighlight()
        onSelectRoom?(room)
        return
      }
      if pointInRing(sx, sy, ring: floor.outline) {
        selectedRoomID = nil
        applyIndoorRoomHighlight()
        onSelectRoom?(nil)
        return
      }
    }
    if let place = places.first(where: { place in
      guard let button = buttons[place.id], !button.isHidden else { return false }
      return button.frame.contains(point)
    }) {
      onSelect?(place)
      return
    }
    let hits = sceneView.hitTest(
      gesture.location(in: self), options: [.searchMode: SCNHitTestSearchMode.all.rawValue])
    if let place = hits.compactMap({ hit in places.first(where: { $0.id == hit.node.name }) }).first
    {
      if place.id != activeIndoorPlan?.placeId {
        onSelect?(place)
      }
    } else if activeIndoorPlan != nil {
      selectedRoomID = nil
      applyIndoorRoomHighlight()
      onSelectRoom?(nil)
    }
  }
  func gestureRecognizer(
    _ gestureRecognizer: UIGestureRecognizer,
    shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer
  ) -> Bool {
    let multi = [twoFingerPan, pinch, rotation]
    return multi.contains(where: { $0 === gestureRecognizer })
      && multi.contains(where: { $0 === otherGestureRecognizer })
  }
  override func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
    if gestureRecognizer === twoFingerPan && mode != .flat {
      let velocity = twoFingerPan.velocity(in: self)
      return abs(velocity.y) <= abs(velocity.x) * 1.5
    }
    return true
  }

}

// Touch selection goes through the map recognizers, including double-tap failure rules.
// VoiceOver keeps direct activation of the same place labels.
private final class CampusPlaceLabel: UILabel {
  var onActivate: (() -> Void)?
  override func accessibilityActivate() -> Bool {
    onActivate?()
    return onActivate != nil
  }
}

// Recognize parallel two-finger motion separately from a pinch or twist.
final class CampusTiltGestureRecognizer: UIGestureRecognizer {
  private var tracked: [UITouch] = []
  private var origins: [CGPoint] = []
  private var previousY: CGFloat = 0
  private(set) var deltaY: CGFloat = 0
  override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
    tracked.append(contentsOf: touches)
    if tracked.count > 2 {
      state = .failed
      return
    }
    if tracked.count == 2 {
      origins = tracked.map { $0.location(in: view) }
      previousY = (origins[0].y + origins[1].y) / 2
    }
  }
  enum Intent { case pending, tilt, other }
  static func intent(_ a: CGPoint, _ b: CGPoint) -> Intent {
    if hypot(a.x - b.x, a.y - b.y) > 12 { return .other }
    guard min(abs(a.y), abs(b.y)) > 7 else { return .pending }
    guard a.y * b.y > 0, abs(a.y + b.y) > abs(a.x + b.x) * 1.5 else { return .other }
    return .tilt
  }
  override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent) {
    guard tracked.count == 2, origins.count == 2 else { return }
    let points = tracked.map { $0.location(in: view) }
    let a = CGPoint(x: points[0].x - origins[0].x, y: points[0].y - origins[0].y)
    let b = CGPoint(x: points[1].x - origins[1].x, y: points[1].y - origins[1].y)
    let y = (points[0].y + points[1].y) / 2
    if state == .possible {
      switch Self.intent(a, b) {
      case .pending: return
      case .other:
        state = .failed
        return
      case .tilt: state = .began
      }
    } else {
      deltaY = y - previousY
      state = .changed
    }
    previousY = y
  }
  override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent) {
    state = state == .began || state == .changed ? .ended : .failed
  }
  override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent) {
    state = .cancelled
  }
  override func reset() {
    tracked = []
    origins = []
    deltaY = 0
  }
}

extension UIColor {
  fileprivate convenience init(campusHex: String) {
    let rgb = UInt32(campusHex.dropFirst(), radix: 16) ?? 0
    self.init(
      red: CGFloat((rgb >> 16) & 255) / 255, green: CGFloat((rgb >> 8) & 255) / 255,
      blue: CGFloat(rgb & 255) / 255, alpha: 1)
  }
}
