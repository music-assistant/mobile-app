import ComposeApp
import Foundation
import Network

/// One browse session. The TXT record of a `_mass._tcp` service holds the
/// server info with its `base_url`, so the browser reads it and resolves nothing.
/// The service type must be listed under `NSBonjourServices` in Info.plist.
final class MassServiceBrowser: NSObject, NativeServiceBrowser {
    private var browser: NWBrowser?

    func start(
        serviceType: String,
        onChange: @escaping ([[String: String]]) -> Void,
        onFailure: @escaping (String) -> Void
    ) {
        let browser = NWBrowser(
            for: .bonjourWithTXTRecord(type: serviceType, domain: nil),
            using: NWParameters()
        )
        browser.browseResultsChangedHandler = { results, _ in
            onChange(Self.records(results))
        }
        browser.stateUpdateHandler = { [weak browser] state in
            switch state {
            case .ready:
                // The results handler stays silent on a network without a server.
                onChange(Self.records(browser?.browseResults ?? []))
            case .failed(let error):
                NativeLog.shared.warn(tag: "MassServiceBrowser", message: "browser .failed: \(error)")
                onFailure("\(error)")
            default:
                break
            }
        }
        self.browser = browser
        browser.start(queue: .main)
    }

    private static func records(_ results: Set<NWBrowser.Result>) -> [[String: String]] {
        results.compactMap { result in
            guard case .bonjour(let txt) = result.metadata else { return nil }
            return txt.dictionary
        }
    }

    func cancel() {
        browser?.browseResultsChangedHandler = nil
        browser?.stateUpdateHandler = nil
        browser?.cancel()
        browser = nil
    }
}
