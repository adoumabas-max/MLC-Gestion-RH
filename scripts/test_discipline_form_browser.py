"""Offline browser regression for M05, with synthetic employees, no server."""
import os
import shutil
import unittest
from pathlib import Path
from bs4 import BeautifulSoup
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[1]
TEMPLATE = Path(os.environ.get('MLC_DISCIPLINE_TEMPLATE', ROOT / 'src/main/resources/templates/discipline/wizard.html'))


class DisciplineFormTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.pw = sync_playwright().start()
        binary = os.environ.get('MLC_CHROMIUM') or shutil.which('chromium')
        cls.browser = cls.pw.chromium.launch(executable_path=binary, headless=True)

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
        assert form['th:action'] == '@{/discipline}'
        assert form['method'] == 'post'
        form['action'] = 'https://fixture.invalid/discipline'
        option = form.select_one('option[th\\:each]')
        if employees:
            option['value'] = '101'
            option.string = 'MLC-FICTIF — Salarié test'
        else:
            option.decompose()
        self.page.set_content('<!doctype html><meta charset=utf-8>' + str(form))
        self.page.evaluate('''() => {
            window.fixtureSubmissions = [];
            document.querySelector('form').addEventListener('submit', e => {
                e.preventDefault();
                window.fixtureSubmissions.push(Object.fromEntries(new FormData(e.target)));
            });
        }''')

    def field(self, name):
        return self.page.locator(f'[name="{name}"]')

    def fill_valid(self):
        self.field('salarieId').select_option('101')
        self.field('dateFaits').fill('2026-11-30')
        self.field('motif').fill('Faits fictifs')
        self.field('sanction').select_option(label='Blâme')

    def submit(self):
        self.page.locator('button[type=submit]').click()

    @property
    def posts(self):
        return self.page.evaluate('window.fixtureSubmissions')

    def assert_blocked(self, field):
        self.assertFalse(self.field(field).evaluate('(el) => el.checkValidity()'))
        self.submit()
        self.assertEqual(self.posts, [])

    def test_employee_explicit(self):
        self.field('dateFaits').fill('2026-11-30')
        self.field('motif').fill('Faits fictifs')
        self.field('sanction').select_option(label='Blâme')
        self.assert_blocked('salarieId')

    def test_sanction_explicit(self):
        self.field('salarieId').select_option('101')
        self.field('dateFaits').fill('2026-11-30')
        self.field('motif').fill('Faits fictifs')
        self.assert_blocked('sanction')

    def test_no_employees(self):
        self.render(employees=False)
        self.field('dateFaits').fill('2026-11-30')
        self.field('motif').fill('Faits fictifs')
        self.field('sanction').select_option(label='Blâme')
        self.assert_blocked('salarieId')

    def test_date_required(self):
        self.fill_valid()
        self.field('dateFaits').fill('')
        self.assert_blocked('dateFaits')

    def test_motif_required(self):
        self.fill_valid()
        self.field('motif').fill('')
        self.assert_blocked('motif')

    def test_motif_whitespace(self):
        self.fill_valid()
        self.field('motif').fill('   ')
        self.assert_blocked('motif')

    def test_valid_without_optional_response(self):
        self.fill_valid()
        self.submit()
        self.assertEqual(self.posts, [{'salarieId': '101', 'dateFaits': '2026-11-30',
            'motif': 'Faits fictifs', 'reponse': '', 'sanction': 'Blâme'}])

    def test_valid_with_response(self):
        self.fill_valid()
        self.field('reponse').fill('Réponse fictive')
        self.submit()
        self.assertEqual(self.posts[0]['reponse'], 'Réponse fictive')
        self.assertEqual(len(self.posts), 1)


if __name__ == '__main__':
    unittest.main(verbosity=2)
