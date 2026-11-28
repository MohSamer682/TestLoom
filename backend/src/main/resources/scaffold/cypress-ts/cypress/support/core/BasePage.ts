/** Core library for page objects: the only place that queries the DOM. */
export abstract class BasePage {
  /** Opens a path relative to baseUrl, e.g. this.open('/login'). */
  protected open(path: string) {
    cy.visit(path)
  }

  /** Preferred locator: a stable data-test attribute. */
  protected byTestId(id: string) {
    return cy.get(`[data-test="${id}"]`)
  }

  protected type(id: string, text: string) {
    this.byTestId(id).clear().type(text)
  }

  protected click(id: string) {
    this.byTestId(id).click()
  }

  protected text(id: string) {
    return this.byTestId(id).invoke('text')
  }
}
