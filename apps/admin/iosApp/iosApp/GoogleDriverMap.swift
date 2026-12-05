import GoogleMaps
import UIKit
import AdminApp

/// 定位页的全屏 Google 地图（Kotlin 侧见 DriverMap.ios.kt）：上班中的司机显示为绿色、行程中为蓝色；
/// 默认以管理员自己的当前位置为中心（系统蓝点只在本机显示，不上传）。
final class GoogleDriverMap: NSObject, NativeDriverMapFactory {
    func makeView() -> UIView {
        let camera = GMSCameraPosition(latitude: 3.1390, longitude: 101.6869, zoom: 10)  // 吉隆坡（拿到位置前）
        let options = GMSMapViewOptions()
        options.camera = camera
        let map = GMSMapView(options: options)
        map.settings.compassButton = true
        map.settings.rotateGestures = false
        return map
    }

    func update(view: UIView, pins: [MapPin], fit: Bool, dark: Bool) {
        guard let map = view as? GMSMapView else { return }
        map.overrideUserInterfaceStyle = dark ? .dark : .light
        map.clear()
        var bounds = GMSCoordinateBounds()
        for pin in pins {
            let position = CLLocationCoordinate2D(latitude: pin.lat, longitude: pin.lng)
            let marker = GMSMarker(position: position)
            marker.title = pin.title
            marker.snippet = pin.snippet
            marker.icon = GMSMarker.markerImage(with: pin.busy ? .systemBlue : .systemGreen)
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
}
