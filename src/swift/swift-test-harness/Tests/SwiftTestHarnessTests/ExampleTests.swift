import Testing
import OnceCell

@Suite("OnceCell Concrete Initialization Tests")
struct OnceCellInitializationTests {
    @Test("A concrete cell retains its first initialized value")
    func testConcreteCellKeepsInitialValue() throws {
        let cell = unsync.IntOnceCell()
        #expect(cell.getOrInit { 314 } == 314)
        #expect(cell.getOrInit { 271 } == 314)
        #expect(cell.get() == 314)
    }
}
