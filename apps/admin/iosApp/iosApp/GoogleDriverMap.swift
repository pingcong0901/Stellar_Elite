import GoogleMaps
import UIKit
import AdminApp

/// 定位页内嵌的 Google 地图（Kotlin 侧见 DriverMap.ios.kt）：上班中的司机显示为绿色、行程中为蓝色。
final class GoogleDriverMap: NSObject, NativeDriverMapFactory {
    func makeView() -> UIView {
        let camera = GMSCameraPosition(latitude: 3.1390, longitude: 101.6869, zoom: 10)  // 吉隆坡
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
}
