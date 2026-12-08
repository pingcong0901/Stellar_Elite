import GoogleMaps
import UIKit
import AdminApp

/// 定位页的全屏 Google 地图（Kotlin 侧见 DriverMap.ios.kt）：司机显示为三角箭头（按行驶方向旋转，
/// 绿色 = 上班中、蓝色 = 行程中），箭头下方显示车牌；点击箭头选中司机并画出今天的行驶轨迹。
/// 默认以管理员自己的当前位置为中心（系统蓝点只在本机显示，不上传）。
final class GoogleDriverMap: NSObject, NativeDriverMapFactory, GMSMapViewDelegate {
    private var listeners: [ObjectIdentifier: MapPinTapListener] = [:]
    private var iconCache: [String: UIImage] = [:]

    func makeView() -> UIView {
        let camera = GMSCameraPosition(latitude: 3.1390, longitude: 101.6869, zoom: 10)  // 吉隆坡（拿到位置前）
        let options = GMSMapViewOptions()
        options.camera = camera
        let map = GMSMapView(options: options)
        map.settings.compassButton = true
        map.settings.rotateGestures = false
        map.delegate = self
        return map
    }

    func setOnPinTap(view: UIView, listener: MapPinTapListener) {
        listeners[ObjectIdentifier(view)] = listener
    }

    func update(view: UIView, pins: [MapPin], fit: Bool, dark: Bool, selectedId: String?, track: [MapPoint]) {
        guard let map = view as? GMSMapView else { return }
        map.overrideUserInterfaceStyle = dark ? .dark : .light
        map.clear()
        if track.count >= 2 {
            let path = GMSMutablePath()
            for p in track { path.add(CLLocationCoordinate2D(latitude: p.lat, longitude: p.lng)) }
            let line = GMSPolyline(path: path)
            line.strokeColor = UIColor(red: 0.184, green: 0.420, blue: 1.0, alpha: 0.9)
            line.strokeWidth = 5
            line.map = map
        }
        var bounds = GMSCoordinateBounds()
        for pin in pins {
            let position = CLLocationCoordinate2D(latitude: pin.lat, longitude: pin.lng)
            let marker = GMSMarker(position: position)
            marker.title = pin.title
            marker.snippet = pin.snippet
            let selected = pin.id == selectedId
            marker.icon = arrowImage(heading: pin.heading, plate: pin.plate, busy: pin.busy, selected: selected)
            marker.groundAnchor = CGPoint(x: 0.5, y: GoogleDriverMap.anchorY)
            marker.userData = pin.id
            marker.zIndex = selected ? 2 : 1
            marker.map = map
            bounds = bounds.includingCoordinate(position)
        }
        guard fit, let first = pins.first else { return }
        if pins.count == 1 {
            map.animate(to: GMSCameraPosition(latitude: first.lat, longitude: first.lng, zoom: 14))
        } else {
            map.animate(with: GMSCameraUpdate.fit(bounds, withPadding: 60))
        }
    }

    func mapView(_ mapView: GMSMapView, didTap marker: GMSMarker) -> Bool {
        if let id = marker.userData as? String { listeners[ObjectIdentifier(mapView)]?.onTap(driverId: id) }
        return false   // 仍显示信息窗
    }

    func center(view: UIView, lat: Double, lng: Double) {
        guard let map = view as? GMSMapView else { return }
        map.isMyLocationEnabled = true
        map.settings.myLocationButton = true
        map.animate(to: GMSCameraPosition(latitude: lat, longitude: lng, zoom: 13))
    }

    func setBottomPadding(view: UIView, points: Double) {
        guard let map = view as? GMSMapView else { return }
        if map.padding.bottom != CGFloat(points) {
            map.padding = UIEdgeInsets(top: 0, left: 0, bottom: CGFloat(points), right: 0)
        }
    }

    // MARK: - 箭头图标

    /// 箭头中心在图片里的纵向位置（0–1）：上面是箭头，下面是车牌。
    private static let anchorY: CGFloat = 0.32

    private func arrowImage(heading: Double, plate: String?, busy: Bool, selected: Bool) -> UIImage {
        let bucket = heading >= 0 ? Int(heading / 5) * 5 : -1
        let key = "\(bucket)|\(plate ?? "")|\(busy)|\(selected)"
        if let cached = iconCache[key] { return cached }
        let arrow: CGFloat = 34
        let font = UIFont.boldSystemFont(ofSize: 12)
        let label = plate ?? ""
        let labelSize = (label as NSString).size(withAttributes: [.font: font])
        let labelW: CGFloat = label.isEmpty ? 0 : labelSize.width + 12
        let labelH: CGFloat = label.isEmpty ? 0 : 20
        let size = CGSize(width: max(arrow, labelW) + 4, height: arrow * 2 + 4)
        let image = UIGraphicsImageRenderer(size: size).image { ctx in
            let g = ctx.cgContext
            let cx = size.width / 2, cy = size.height * GoogleDriverMap.anchorY, r = arrow / 2
            g.saveGState()
            g.translateBy(x: cx, y: cy)
            g.rotate(by: CGFloat(max(heading, 0)) * .pi / 180)
            let path = UIBezierPath()
            path.move(to: CGPoint(x: 0, y: -r))                 // 尖端朝行驶方向
            path.addLine(to: CGPoint(x: r * 0.78, y: r * 0.85))
            path.addLine(to: CGPoint(x: 0, y: r * 0.45))
            path.addLine(to: CGPoint(x: -r * 0.78, y: r * 0.85))
            path.close()
            (busy ? UIColor(red: 0.184, green: 0.420, blue: 1.0, alpha: 1) : UIColor(red: 0.133, green: 0.627, blue: 0.420, alpha: 1)).setFill()
            path.fill()
            (selected ? UIColor(red: 1.0, green: 0.69, blue: 0.125, alpha: 1) : UIColor.white).setStroke()
            path.lineWidth = selected ? 3.5 : 2
            path.lineJoinStyle = .round
            path.stroke()
            g.restoreGState()
            if !label.isEmpty {
                let rect = CGRect(x: cx - labelW / 2, y: cy + r + 4, width: labelW, height: labelH)
                UIColor(white: 0.08, alpha: 0.9).setFill()
                UIBezierPath(roundedRect: rect, cornerRadius: labelH / 2).fill()
                (label as NSString).draw(at: CGPoint(x: rect.midX - labelSize.width / 2, y: rect.midY - labelSize.height / 2),
                                         withAttributes: [.font: font, .foregroundColor: UIColor.white])
            }
        }
        iconCache[key] = image
        return image
    }
}
