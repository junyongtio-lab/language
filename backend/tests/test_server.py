import json, threading, unittest
from urllib.request import Request,urlopen
from urllib.error import HTTPError
from server import Gateway, ClientError, make_server, CODES, VOICES

class FakeProvider:
    def __init__(self): self.calls=[]
    def translate(self,text,source,target): self.calls.append((text,source,target)); return 'Hello' if target=='en' else '你好'
    def speak(self,text,locale): self.calls.append((text,locale)); return 'YWJj'

class GatewayTests(unittest.TestCase):
    def setUp(self): self.provider=FakeProvider(); self.gateway=Gateway('x'*32,self.provider,2,3)
    def test_mandarin_english(self):
        self.assertEqual(self.gateway.process('/v1/translate',{'text':'你好','source':'zh-CN','target':'en'}),{'translation':'Hello'})
        self.assertEqual(self.provider.calls,[('你好','zh-CN','en')])
    def test_english_mandarin(self): self.assertEqual(self.gateway.process('/v1/translate',{'text':'Hello','source':'en','target':'zh-CN'})['translation'],'你好')
    def test_cantonese(self): self.gateway.process('/v1/translate',{'text':'你好','source':'yue','target':'en'}); self.assertEqual(self.provider.calls[0][1],'yue')
    def test_same_language(self): self.assertEqual(self.gateway.process('/v1/translate',{'text':'hi','source':'en','target':'en'})['translation'],'hi'); self.assertFalse(self.provider.calls)
    def test_voice(self): self.assertEqual(self.gateway.process('/v1/speak',{'text':'Hello','locale':'en-US'})['audio'],'YWJj')
    def test_bad_language(self):
        for code in ['invalid',[],None]:
            with self.assertRaises(ClientError): self.gateway.process('/v1/translate',{'text':'hi','source':'en','target':code})
    def test_bad_text(self):
        for text in ['',None,[], 'x'*2001,'你'*2000]:
            with self.assertRaises(ClientError): self.gateway.process('/v1/translate',{'text':text,'source':'en','target':'ms'})
    def test_bad_voice(self):
        with self.assertRaises(ClientError): self.gateway.process('/v1/speak',{'text':'hello','locale':'invalid'})
    def test_rate_limit(self):
        self.gateway.quota(); self.gateway.quota()
        with self.assertRaises(ClientError) as ctx: self.gateway.quota()
        self.assertEqual(ctx.exception.status,429)
    def test_auth(self): self.assertTrue(self.gateway.authorized('Bearer '+'x'*32)); self.assertFalse(self.gateway.authorized('Bearer bad'))
    def test_catalog(self): self.assertGreaterEqual(len(CODES),70); self.assertTrue({'en','ms','yue','zh-CN','ta'}<=CODES); self.assertIn('yue-HK',VOICES)
    def test_http(self):
        server=make_server(self.gateway,port=0); thread=threading.Thread(target=server.serve_forever,daemon=True); thread.start()
        try:
            url='http://127.0.0.1:'+str(server.server_port)
            with urlopen(url+'/health') as r: self.assertEqual(json.load(r),{'status':'ok'})
            data=json.dumps({'text':'你好','source':'zh-CN','target':'en'}).encode()
            req=Request(url+'/v1/translate',data=data,headers={'Content-Type':'application/json','Authorization':'Bearer '+'x'*32})
            with urlopen(req) as r: self.assertEqual(json.load(r),{'translation':'Hello'})
            with self.assertRaises(HTTPError) as ctx: urlopen(Request(url+'/v1/translate',data=data,headers={'Content-Type':'application/json'}))
            self.assertEqual(ctx.exception.code,401)
        finally: server.shutdown(); server.server_close(); thread.join()

if __name__=='__main__': unittest.main()
