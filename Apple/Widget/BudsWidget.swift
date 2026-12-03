import SwiftUI
import WidgetKit

struct BudsTimelineProvider: TimelineProvider {
    func placeholder(in context: Context) -> BudsEntry { BudsEntry(date: Date(), snapshot: .placeholder) }

    func getSnapshot(in context: Context, completion: @escaping (BudsEntry) -> Void) {
        completion(BudsEntry(date: Date(), snapshot: SharedBudsStore.load() ?? (context.isPreview ? .placeholder : nil)))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<BudsEntry>) -> Void) {
        let now = Date()
        completion(Timeline(entries: [BudsEntry(date: now, snapshot: SharedBudsStore.load())],
                            policy: .after(now.addingTimeInterval(15 * 60))))
    }
}

@main
struct BudsWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "BudsBatteryWidget", provider: BudsTimelineProvider()) { entry in
            BudsWidgetView(entry: entry)
        }
        .configurationDisplayName("Galaxy Buds")
        .description("Left, right and case battery from the last reading.")
        #if os(iOS)
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryRectangular])
        #else
        .supportedFamilies([.systemSmall, .systemMedium])
        #endif
    }
}
