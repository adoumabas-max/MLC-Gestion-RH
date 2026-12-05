"""Local HTML regression tests; no server, real employee, or network.
Requires installed playwright, bs4 and Chromium. Thymeleaf is not executed.
"""
import os
import shutil
import unittest
from pathlib import Path
from bs4 import BeautifulSoup
from playwright.sync_api import sync_playwright

TEMPLATE = Path(__file__).resolve().parents[1] / 'src/main/resources/templates/paie/wizard.html'

class PaieFormTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.pw = sync_playwright().start()
        cls.browser = cls.pw.chromium.launch(executable_path=os.environ.get('MLC_CHROMIUM') or shutil.which('chromium'), headless=True)

    @classmethod
    def tearDownClass(cls):
        cls.browser.close()
        cls.pw.stop()

    def setUp(self):
        self.page = self.browser.new_page()
        self.page.route('**/*', lambda route: route.abort())
        self.render()

    def tearDown(self):
        self.page.close()

    def render(self, employees=True):
        soup = BeautifulSoup(TEMPLATE.read_text(), 'html.parser')
        form = soup.find('form')
        self.assertEqual(form['th:action'], '@{/paie/calculer}')
        self.assertEqual(form['method'], 'post')
        option = form.select_one('option[th\\:each]')
        if employees:
            option['value'] = '101'
            option.string = 'MLC-FICTIF'
        else:
            option.decompose()
        self.page.set_content('<!doctype html>' + str(form))
        self.page.evaluate('''() => {
          window.posts = [];
          document.querySelector('form').addEventListener('submit', e => {
            e.preventDefault(); window.posts.push(Object.fromEntries(new FormData(e.target)));
          });
        }''')

    def field(self, name):
        return self.page.locator(f'[name="{name}"]')

    def submit(self):
        self.page.locator('button[type=submit]').click()
        return self.page.evaluate('window.posts')

    def test_employee_explicit(self):
        self.field('periode').fill('2026-12')
        self.assertEqual(self.submit(), [])

    def test_no_employees(self):
        self.render(employees=False)
        self.field('periode').fill('2026-12')
        self.assertEqual(self.submit(), [])

    def test_period_required(self):
        self.field('salarieId').select_option('101')
        self.assertEqual(self.submit(), [])

    def test_period_invalid(self):
        self.field('salarieId').select_option('101')
        for period in ('2026-00','2026-13','2026-1','abc','2026-12-01',' 2026-12'):
            with self.subTest(period=period):
                self.field('periode').fill(period)
                self.assertEqual(self.submit(), [])

    def test_valid_payload(self):
        self.field('salarieId').select_option('101')
        self.field('periode').fill('2026-12')
        self.assertEqual(self.submit(), [{'salarieId':'101','periode':'2026-12'}])

    def test_model_and_validation_contract(self):
        soup = BeautifulSoup(TEMPLATE.read_text(), 'html.parser')
        calc, valid = soup.find_all('form')
        self.assertEqual(calc.select_one('option[th\\:each]')['th:selected'], '${salarie != null and s.id == salarie.id}')
        self.assertEqual(calc.select_one('[name=periode]')['th:value'], '${periode}')
        self.assertEqual(valid['th:action'], '@{/paie/valider}')
        self.assertEqual(valid['method'], 'post')
        self.assertEqual(valid['sec:authorize'], "hasAnyRole('DRH','PAIE')")
        self.assertEqual({i['name']: i['th:value'] for i in valid.find_all('input')}, {'salarieId':'${salarie.id}','periode':'${periode}','simulationId':'${simulationId}'})
        self.assertIn('recalcule',valid.get_text())

if __name__ == '__main__':
    unittest.main(verbosity=2)
